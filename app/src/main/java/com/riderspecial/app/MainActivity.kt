package com.riderspecial.app

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import java.util.Locale

// ==================== THEME COLORS ====================
object AppColors {
    // Rider Panel (Dark Charcoal + Champagne Gold)
    val RiderBg = Color(0xFF0E0F12)
    val RiderCard = Color(0xFF181A20)
    val RiderCardAlt = Color(0xFF22252E)
    val Gold = Color(0xFFF5C842)
    val GoldDark = Color(0xFFC99B1D)
    val GoldSoft = Color(0x33F5C842)
    val Green = Color(0xFF22C55E)
    val GreenDark = Color(0xFF15803D)
    val Red = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)

    // Admin Panel (Royal Blue + Golden Yellow Glow)
    val AdminBg = Color(0xFF041438)
    val AdminBgTop = Color(0xFF07235C)
    val AdminCard = Color(0xFF0A2A6B)
    val AdminCardDark = Color(0xFF061B4A)
    val AdminBlueBorder = Color(0xFF2563EB)
    val AdminGoldBorder = Color(0xFFFACC15)
}

// ==================== DATA MODELS ====================
data class VehicleOption(
    val id: String,
    val label: String,
    val hindiLabel: String,
    val icon: ImageVector,
    val accent: Color
)

data class RiderRecord(
    val mobileId: String,
    val name: String,
    val vehicle: String,
    val validityDays: Int,
    val ridesAccepted: Int,
    val totalEarning: Int,
    val todayEarning: Int,
    val isOnline: Boolean,
    val isBlocked: Boolean,
    val photoUri: String? = null
)

enum class AppScreen { SETUP, RIDER, ADMIN }

val VEHICLE_OPTIONS = listOf(
    VehicleOption("bike", "Bike", "बाइक", Icons.Default.TwoWheeler, Color(0xFFF59E0B)),
    VehicleOption("scooty", "Scooty", "स्कूटी", Icons.Default.ElectricMoped, Color(0xFF38BDF8)),
    VehicleOption("ev_scooty", "EV Scooty", "ईवी स्कूटी", Icons.Default.ElectricScooter, Color(0xFF4ADE80)),
    VehicleOption("auto", "Auto", "ऑटो", Icons.Default.LocalTaxi, Color(0xFFFACC15)),
    VehicleOption("e_rickshaw", "E-Rickshaw", "ई-रिक्शा", Icons.Default.AirportShuttle, Color(0xFF60A5FA)),
    VehicleOption("cab", "Cab / Car", "कैब / कार", Icons.Default.DirectionsCar, Color(0xFFF87171))
)

// ==================== SHARED PREFERENCES STORAGE ====================
class RiderStorage(context: Context) {
    private val prefs = context.getSharedPreferences("captain_smart_pro_prefs", Context.MODE_PRIVATE)

    fun saveRider(
        mobile: String,
        name: String,
        vehicle: String,
        validityDays: Int,
        photoUri: String?
    ) {
        prefs.edit().apply {
            putString("last_mobile", mobile)
            putString("rider_${mobile}_name", name)
            putString("rider_${mobile}_vehicle", vehicle)
            putInt("rider_${mobile}_validity", validityDays)
            if (photoUri != null) putString("rider_${mobile}_photo", photoUri)
            apply()
        }
    }

    fun getRiderValidity(mobile: String): Int? {
        val key = "rider_${mobile}_validity"
        return if (prefs.contains(key)) prefs.getInt(key, 0) else null
    }

    fun getRiderName(mobile: String): String = prefs.getString("rider_${mobile}_name", "") ?: ""
    fun getRiderVehicle(mobile: String): String = prefs.getString("rider_${mobile}_vehicle", "Bike") ?: "Bike"
    fun getLastMobile(): String = prefs.getString("last_mobile", "") ?: ""
    fun getBonusDays(): Int = prefs.getInt("admin_bonus_days", 5)
    fun setBonusDays(days: Int) = prefs.edit().putInt("admin_bonus_days", days).apply()
    fun getFreeTrialDays(): Int = prefs.getInt("admin_trial_days", 7)
    fun setFreeTrialDays(days: Int) = prefs.edit().putInt("admin_trial_days", days).apply()
    fun getBroadcastMessage(): String =
        prefs.getString("admin_broadcast", "sarathy (7358522021): Welcome to Dibrugarh Fleet!") ?: ""
    fun setBroadcastMessage(msg: String) = prefs.edit().putString("admin_broadcast", msg).apply()
}

// ==================== MAIN ACTIVITY ====================
class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AppColors.Gold,
                    background = AppColors.RiderBg,
                    surface = AppColors.RiderCard
                )
            ) {
                CaptainSmartProApp(
                    onSpeak = { message, enabled ->
                        if (enabled) speak(message)
                    }
                )
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("en", "IN"))
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    private fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "csp_tts")
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

// ==================== ROOT APP STATE ====================
@Composable
fun CaptainSmartProApp(onSpeak: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val storage = remember { RiderStorage(context) }

    var currentScreen by remember { mutableStateOf(AppScreen.SETUP) }

    // Rider Identity & Profile
    var riderName by remember { mutableStateOf("Rahul Roy") }
    var riderMobile by remember { mutableStateOf(storage.getLastMobile().ifEmpty { "9954681428" }) }
    var selectedVehicle by remember { mutableStateOf("Bike") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var referCodeInput by remember { mutableStateOf("") }
    var validityDays by remember { mutableStateOf(storage.getRiderValidity(riderMobile) ?: 30) }

    // Admin Global Settings
    var adminBonusDays by remember { mutableStateOf(storage.getBonusDays()) }
    var adminTrialDays by remember { mutableStateOf(storage.getFreeTrialDays()) }
    var broadcastAlert by remember { mutableStateOf(storage.getBroadcastMessage()) }
    var adminCallEnabled by remember { mutableStateOf(true) }

    // Rider Panel Preferences
    var autoAcceptOn by remember { mutableStateOf(true) }
    var parcelModeOn by remember { mutableStateOf(false) }
    var openRideModeOn by remember { mutableStateOf(false) }
    var pickupRuleOn by remember { mutableStateOf(false) }
    var dropRuleOn by remember { mutableStateOf(false) }
    var minFareRuleOn by remember { mutableStateOf(true) }
    var aiHelpOn by remember { mutableStateOf(true) }
    var onlyRapidoOn by remember { mutableStateOf(true) }
    var ttsSoundOn by remember { mutableStateOf(true) }

    // Call Dialog State (with Auto-End / DN button)
    var activeCallTitle by remember { mutableStateOf<String?>(null) }

    // Sample Fleet Database
    val fleetRiders = remember {
        mutableStateListOf(
            RiderRecord("9954681428", "Rahul Roy", "Bike", 30, 4807, 1060, 480, true, false),
            RiderRecord("9954012345", "Babatu Keot", "E-Rickshaw", 25, 112, 4200, 320, true, false),
            RiderRecord("7358522021", "Sarathy Das", "Auto", 12, 340, 8900, 160, false, false),
            RiderRecord("8822011223", "Raju Sharma", "EV Scooty", 45, 89, 2100, 0, false, true)
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (currentScreen) {
            AppScreen.SETUP -> SetupLoginScreen(
                initialName = riderName,
                initialMobile = riderMobile,
                initialVehicle = selectedVehicle,
                photoUri = photoUri,
                referCode = referCodeInput,
                adminBonusDays = adminBonusDays,
                storage = storage,
                onPhotoPicked = { photoUri = it },
                onReferChange = { referCodeInput = it },
                onOpenAdminDirect = {
                    onSpeak("Opening Admin Panel", ttsSoundOn)
                    currentScreen = AppScreen.ADMIN
                },
                onSaveAndOpenRider = { name, mobile, vehicle, bonusApplied ->
                    riderName = name
                    riderMobile = mobile
                    selectedVehicle = vehicle

                    val existingValidity = storage.getRiderValidity(mobile)
                    val newValidity = if (existingValidity != null) {
                        // Same mobile ID restores existing validity!
                        existingValidity
                    } else {
                        adminTrialDays + (if (bonusApplied) adminBonusDays else 0)
                    }

                    validityDays = newValidity
                    storage.saveRider(mobile, name, vehicle, newValidity, photoUri?.toString())

                    val existingIndex = fleetRiders.indexOfFirst { it.mobileId == mobile }
                    if (existingIndex >= 0) {
                        val old = fleetRiders[existingIndex]
                        fleetRiders[existingIndex] = old.copy(
                            name = name,
                            vehicle = vehicle,
                            validityDays = newValidity
                        )
                    } else {
                        fleetRiders.add(
                            0,
                            RiderRecord(mobile, name, vehicle, newValidity, 0, 0, 0, true, false)
                        )
                    }

                    val msg = if (existingValidity != null) {
                        "Welcome back $name. Remaining validity $newValidity days"
                    } else {
                        "Account created. Validity $newValidity days"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    onSpeak(msg, ttsSoundOn)
                    currentScreen = AppScreen.RIDER
                }
            )

            AppScreen.RIDER -> RiderPanelScreen(
                riderName = riderName,
                riderMobile = riderMobile,
                vehicle = selectedVehicle,
                validityDays = validityDays,
                autoAcceptOn = autoAcceptOn,
                parcelModeOn = parcelModeOn,
                openRideModeOn = openRideModeOn,
                pickupRuleOn = pickupRuleOn,
                dropRuleOn = dropRuleOn,
                minFareRuleOn = minFareRuleOn,
                aiHelpOn = aiHelpOn,
                onlyRapidoOn = onlyRapidoOn,
                ttsSoundOn = ttsSoundOn,
                broadcastAlert = broadcastAlert,
                onToggleAutoAccept = {
                    autoAcceptOn = it
                    onSpeak("Auto Accept ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleParcel = {
                    parcelModeOn = it
                    onSpeak("Parcel Mode ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleOpenRide = {
                    openRideModeOn = it
                    onSpeak("Open Ride Mode ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onTogglePickup = {
                    pickupRuleOn = it
                    onSpeak("Pickup Rule ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleDrop = {
                    dropRuleOn = it
                    onSpeak("Drop Rule ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleMinFare = {
                    minFareRuleOn = it
                    onSpeak("Minimum Fare Rule ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleAiHelp = {
                    aiHelpOn = it
                    onSpeak("AI Help ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleOnlyRapido = {
                    onlyRapidoOn = it
                    onSpeak("Only Rapido ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onToggleTts = {
                    ttsSoundOn = it
                    if (it) onSpeak("Sound enabled", true)
                },
                onCallAdmin = {
                    onSpeak("Calling Admin", ttsSoundOn)
                    activeCallTitle = "Calling Admin (Dibrugarh Fleet)"
                },
                onOpenAdmin = {
                    onSpeak("Admin Panel", ttsSoundOn)
                    currentScreen = AppScreen.ADMIN
                },
                onOpenSetup = { currentScreen = AppScreen.SETUP },
                onSavePrefs = {
                    onSpeak("Rider preferences saved", ttsSoundOn)
                    Toast.makeText(context, "Rider Preferences Saved!", Toast.LENGTH_SHORT).show()
                }
            )

            AppScreen.ADMIN -> AdminPanelScreen(
                fleetRiders = fleetRiders,
                broadcastAlert = broadcastAlert,
                adminBonusDays = adminBonusDays,
                adminTrialDays = adminTrialDays,
                adminCallEnabled = adminCallEnabled,
                onToggleAdminCall = {
                    adminCallEnabled = it
                    onSpeak("Call mode ${if (it) "ON" else "OFF"}", ttsSoundOn)
                },
                onSendBroadcast = { msg ->
                    broadcastAlert = msg
                    storage.setBroadcastMessage(msg)
                    onSpeak("Message sent to all riders", ttsSoundOn)
                    Toast.makeText(context, "Broadcast Sent!", Toast.LENGTH_SHORT).show()
                },
                onUpdateBonusDays = { days ->
                    adminBonusDays = days
                    storage.setBonusDays(days)
                    onSpeak("Referral bonus set to $days days", ttsSoundOn)
                },
                onUpdateTrialDays = { days ->
                    adminTrialDays = days
                    storage.setFreeTrialDays(days)
                    onSpeak("Free trial set to $days days", ttsSoundOn)
                },
                onAdjustRiderValidity = { mobile, delta ->
                    val idx = fleetRiders.indexOfFirst { it.mobileId == mobile }
                    if (idx >= 0) {
                        val r = fleetRiders[idx]
                        val updated = (r.validityDays + delta).coerceAtLeast(0)
                        fleetRiders[idx] = r.copy(validityDays = updated)
                        storage.saveRider(r.mobileId, r.name, r.vehicle, updated, r.photoUri)
                        if (mobile == riderMobile) validityDays = updated
                        onSpeak("${r.name} validity $updated days", ttsSoundOn)
                    }
                },
                onToggleBlockRider = { mobile ->
                    val idx = fleetRiders.indexOfFirst { it.mobileId == mobile }
                    if (idx >= 0) {
                        val r = fleetRiders[idx]
                        fleetRiders[idx] = r.copy(isBlocked = !r.isBlocked)
                        onSpeak("${r.name} ${if (!r.isBlocked) "Blocked" else "Unblocked"}", ttsSoundOn)
                    }
                },
                onCallRider = { rider ->
                    onSpeak("Calling ${rider.name}", ttsSoundOn)
                    activeCallTitle = "Calling ${rider.name} (${rider.mobileId})"
                },
                onSwitchToRider = {
                    onSpeak("Opening Rider Panel", ttsSoundOn)
                    currentScreen = AppScreen.RIDER
                }
            )
        }

        // Calling Modal with Auto-End (DN) timer
        if (activeCallTitle != null) {
            CallDialogWithAutoEnd(
                title = activeCallTitle ?: "",
                onEndCall = { reason ->
                    activeCallTitle = null
                    onSpeak(reason, ttsSoundOn)
                    Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

// ==================== 1. SETUP / LOGIN SCREEN ====================
@Composable
fun SetupLoginScreen(
    initialName: String,
    initialMobile: String,
    initialVehicle: String,
    photoUri: Uri?,
    referCode: String,
    adminBonusDays: Int,
    storage: RiderStorage,
    onPhotoPicked: (Uri?) -> Unit,
    onReferChange: (String) -> Unit,
    onOpenAdminDirect: () -> Unit,
    onSaveAndOpenRider: (String, String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var mobile by remember { mutableStateOf(initialMobile) }
    var selectedVehicle by remember { mutableStateOf(initialVehicle) }

    val existingValidity = remember(mobile) {
        if (mobile.length >= 10) storage.getRiderValidity(mobile) else null
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> onPhotoPicked(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.RiderBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Top Header with Admin shortcut
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.GoldSoft)
                        .border(1.dp, AppColors.Gold, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = AppColors.Gold)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Captain Smart Pro", color = AppColors.Gold, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Rider ID & Vehicle Setup", color = AppColors.TextMuted, fontSize = 12.sp)
                }
            }
            OutlinedButton(
                onClick = onOpenAdminDirect,
                border = BorderStroke(1.dp, AppColors.Gold),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("ADMIN", color = AppColors.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Photo Picker Card
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
            border = BorderStroke(1.dp, Color(0xFF2E323D)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppColors.RiderCardAlt)
                        .border(1.5.dp, AppColors.Gold, RoundedCornerShape(14.dp))
                        .clickable { photoLauncher.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    if (photoUri != null) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AppColors.Green, modifier = Modifier.size(30.dp))
                    } else {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(28.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Profile Photo", color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        if (photoUri != null) "Photo selected! Tap to change." else "Tap camera box to upload photo.",
                        color = AppColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Name & Mobile Number (Unique ID)
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
            border = BorderStroke(1.dp, Color(0xFF2E323D)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Full Name", color = AppColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Enter Rider Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Gold,
                        unfocusedBorderColor = Color(0xFF333845),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mobile Number (Unique ID)", color = AppColors.TextMuted, fontSize = 12.sp)
                    if (existingValidity != null) {
                        Text(
                            "Existing: $existingValidity days left",
                            color = AppColors.Green,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { if (it.length <= 10) mobile = it.filter(Char::isDigit) },
                    placeholder = { Text("10-digit Mobile Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Gold,
                        unfocusedBorderColor = Color(0xFF333845),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Vehicle Selector (3D-styled Cards)
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
            border = BorderStroke(1.dp, Color(0xFF2E323D)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Select Vehicle", color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(selectedVehicle, color = AppColors.Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                for (row in VEHICLE_OPTIONS.chunked(3)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (v in row) {
                            val isSelected = selectedVehicle.equals(v.label, ignoreCase = true)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) AppColors.GoldSoft else AppColors.RiderCardAlt)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) AppColors.Gold else Color(0xFF2E323D),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { selectedVehicle = v.label }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(v.accent.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(v.icon, contentDescription = v.label, tint = v.accent, modifier = Modifier.size(22.dp))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(v.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(v.hindiLabel, color = AppColors.TextMuted, fontSize = 10.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Referral Code Card
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
            border = BorderStroke(1.dp, Color(0xFF2E323D)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Referral Code (Optional)", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("+$adminBonusDays Days Bonus", color = AppColors.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = referCode,
                    onValueChange = onReferChange,
                    placeholder = { Text("Enter friend's code / mobile") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Gold,
                        unfocusedBorderColor = Color(0xFF333845),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Button(
            onClick = {
                val safeName = name.ifBlank { "Rider" }
                val safeMobile = mobile.ifBlank { "9954681428" }
                onSaveAndOpenRider(safeName, safeMobile, selectedVehicle, referCode.isNotBlank())
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.Gold),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Save & Open Rider Panel →", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

// ==================== 2. RIDER PANEL (Matches Screenshot 1000223821.png) ====================
@Composable
fun RiderPanelScreen(
    riderName: String,
    riderMobile: String,
    vehicle: String,
    validityDays: Int,
    autoAcceptOn: Boolean,
    parcelModeOn: Boolean,
    openRideModeOn: Boolean,
    pickupRuleOn: Boolean,
    dropRuleOn: Boolean,
    minFareRuleOn: Boolean,
    aiHelpOn: Boolean,
    onlyRapidoOn: Boolean,
    ttsSoundOn: Boolean,
    broadcastAlert: String,
    onToggleAutoAccept: (Boolean) -> Unit,
    onToggleParcel: (Boolean) -> Unit,
    onToggleOpenRide: (Boolean) -> Unit,
    onTogglePickup: (Boolean) -> Unit,
    onToggleDrop: (Boolean) -> Unit,
    onToggleMinFare: (Boolean) -> Unit,
    onToggleAiHelp: (Boolean) -> Unit,
    onToggleOnlyRapido: (Boolean) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onCallAdmin: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenSetup: () -> Unit,
    onSavePrefs: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.RiderBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // ADMIN Chip
                Surface(
                    color = Color(0xFF2B2310),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AppColors.GoldDark),
                    modifier = Modifier.clickable { onOpenAdmin() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ADMIN", color = AppColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("Captain Smart Pro", color = AppColors.Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("$riderName • $riderMobile • $vehicle", color = AppColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("● Admin Online", color = AppColors.Green, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = Color(0xFF2B2310),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AppColors.GoldDark)
                    ) {
                        Text(
                            "⏳ ${validityDays}d left",
                            color = AppColors.Gold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = AppColors.Gold)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Broadcast Banner
            Surface(
                color = Color(0xFF1A1F2B),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AppColors.GoldDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "📢 $broadcastAlert",
                    color = AppColors.Gold,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            // KPI Summary Strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RiderKpiBox("Total Rides Accepted", "4807", "(Your Rides)", Icons.Default.CheckCircle, Modifier.weight(1f))
                RiderKpiBox("Total Earning", "₹1,060", "(Your Income)", Icons.Default.CurrencyRupee, Modifier.weight(1f))
            }

            Spacer(Modifier.height(10.dp))

            // Permission Action Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PermissionBarButton("DOWNLOADED APPS", Icons.Default.Download)
                PermissionBarButton("BATTERY SETTINGS", Icons.Default.Bolt)
                PermissionBarButton("DISPLAY OVER APPS", Icons.Default.Layers)
            }

            Spacer(Modifier.height(12.dp))

            // Rapido Auto-Accept Card
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1C180D)),
                border = BorderStroke(1.5.dp, AppColors.Gold),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("⚡ Rapido", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("Dibrugarh Fleet Dispatcher ($vehicle)", color = AppColors.TextMuted, fontSize = 11.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (autoAcceptOn) "● 0.00ms Auto-Accept Active" else "● Auto-Accept Paused",
                                color = if (autoAcceptOn) AppColors.Green else AppColors.Red,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Switch(
                            checked = autoAcceptOn,
                            onCheckedChange = onToggleAutoAccept,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = AppColors.Gold)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onCallAdmin,
                            border = BorderStroke(1.dp, AppColors.GoldDark),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("📍 SHARE LIVE LOCATION", color = AppColors.Gold, fontSize = 10.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onToggleParcel(!parcelModeOn) },
                            border = BorderStroke(1.dp, if (parcelModeOn) AppColors.Green else Color(0xFF3F4554)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "📦 PARCEL: ${if (parcelModeOn) "ON" else "OFF"}",
                                color = if (parcelModeOn) AppColors.Green else Color.White,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Rider Ride Rules Card
            Card(
                colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
                border = BorderStroke(1.dp, Color(0xFF2E323D)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("🎯 Rider Ride Rules (On/Off Per Filter)", color = AppColors.Gold, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    RuleRow("⚡ Open Ride Mode", openRideModeOn, onToggleOpenRide)
                    RuleRow("📍 Pickup (Km) [1.0]", pickupRuleOn, onTogglePickup)
                    RuleRow("🏁 Drop / Trip (Km) [4.0]", dropRuleOn, onToggleDrop)
                    RuleRow("💰 Min Fare (₹) [100]", minFareRuleOn, onToggleMinFare)
                    RuleRow("🤖 AI Help", aiHelpOn, onToggleAiHelp)
                    RuleRow("⚡ Only Rapido", onlyRapidoOn, onToggleOnlyRapido)
                    RuleRow("🔊 Play Sound / TTS", ttsSoundOn, onToggleTts)

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onSavePrefs,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Green),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("SAVE RIDER PREFERENCES", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Slide-over / Dropdown Menu matching screenshot 1000223821.png
        if (menuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { menuExpanded = false }
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF191B20)),
                    border = BorderStroke(1.dp, AppColors.GoldDark),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 56.dp, end = 12.dp)
                        .width(240.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Captain Smart Pro Menu", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Menu Options", color = AppColors.TextMuted, fontSize = 11.sp)
                        HorizontalDivider(color = Color(0xFF2D313C), modifier = Modifier.padding(vertical = 8.dp))
                        DrawerMenuItem(Icons.Default.History, "History", "12h Rapido Rides") { menuExpanded = false }
                        DrawerMenuItem(Icons.Default.Call, "Admin Call", "Direct Fleet Support") { menuExpanded = false; onCallAdmin() }
                        DrawerMenuItem(Icons.Default.CardGiftcard, "Refer & Earn (3D)", "+5 Days Bonus") { menuExpanded = false }
                        DrawerMenuItem(Icons.Default.Sell, "Subscription Plan (3D)", "₹49 / Month") { menuExpanded = false }
                        DrawerMenuItem(Icons.Default.Chat, "Live Chat", "12h HD Media") { menuExpanded = false }
                        DrawerMenuItem(Icons.Default.Edit, "Edit Profile / Vehicle", "Change ID or Vehicle") { menuExpanded = false; onOpenSetup() }
                        DrawerMenuItem(Icons.Default.AdminPanelSettings, "Admin Panel", "Fleet Management") { menuExpanded = false; onOpenAdmin() }
                    }
                }
            }
        }
    }
}

@Composable
fun RiderKpiBox(label: String, value: String, sub: String, icon: ImageVector, modifier: Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AppColors.RiderCard),
        border = BorderStroke(1.dp, Color(0xFF2E323D)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, color = AppColors.TextMuted, fontSize = 10.sp, textAlign = TextAlign.Center)
            Text(value, color = AppColors.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = AppColors.TextMuted, fontSize = 10.sp)
        }
    }
}

@Composable
fun PermissionBarButton(label: String, icon: ImageVector) {
    Surface(
        color = AppColors.RiderCardAlt,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF2E323D)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }
}

@Composable
fun RuleRow(label: String, isOn: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!isOn) }
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
        Text(
            if (isOn) "[ON]" else "[OFF]",
            color = if (isOn) AppColors.Green else AppColors.TextMuted,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
    }
}

@Composable
fun DrawerMenuItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = AppColors.Gold, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = AppColors.TextMuted, fontSize = 10.sp)
        }
    }
}

// ==================== 3. ADMIN PANEL (Matches Screenshot 1000224933.png) ====================
@Composable
fun AdminPanelScreen(
    fleetRiders: List<RiderRecord>,
    broadcastAlert: String,
    adminBonusDays: Int,
    adminTrialDays: Int,
    adminCallEnabled: Boolean,
    onToggleAdminCall: (Boolean) -> Unit,
    onSendBroadcast: (String) -> Unit,
    onUpdateBonusDays: (Int) -> Unit,
    onUpdateTrialDays: (Int) -> Unit,
    onAdjustRiderValidity: (String, Int) -> Unit,
    onToggleBlockRider: (String) -> Unit,
    onCallRider: (RiderRecord) -> Unit,
    onSwitchToRider: () -> Unit
) {
    var messageInput by remember { mutableStateOf("") }
    var bonusInput by remember { mutableStateOf(adminBonusDays.toString()) }
    var trialInput by remember { mutableStateOf(adminTrialDays.toString()) }
    var showRidersList by remember { mutableStateOf(false) }

    val totalRiders = 149 + (fleetRiders.size - 4).coerceAtLeast(0)
    val onlineCount = fleetRiders.count { it.isOnline }
    val totalEarning = fleetRiders.sumOf { it.totalEarning }
    val todayEarning = fleetRiders.sumOf { it.todayEarning }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AppColors.AdminBgTop, AppColors.AdminBg)
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        // Header matching 1000224933.png
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.AdminCard)
                        .border(1.5.dp, AppColors.AdminBlueBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.TwoWheeler, contentDescription = null, tint = AppColors.AdminGoldBorder, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Row {
                        Text("Captain ", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("Smart Pro", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                    Text("Admin Panel • Dibrugarh Fleet", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                }
            }
            Button(
                onClick = { onToggleAdminCall(!adminCallEnabled) },
                colors = ButtonDefaults.buttonColors(containerColor = if (adminCallEnabled) AppColors.AdminGoldBorder else Color(0xFF475569)),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Call, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (adminCallEnabled) "CALL ON" else "CALL OFF", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Rider Audio & Message Alert Card
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.AdminCard),
            border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text("📢 Rider Audio & Message Alert", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(broadcastAlert, color = Color.White, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(8.dp))

        // Payment Alert Bar
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF332704)),
            border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AppColors.AdminGoldBorder, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Payment Alerts: No pending payment", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // 4 KPI Tiles Grid (2x2)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminKpiCard("Total Riders", "$totalRiders", "Tap List", Modifier.weight(1f)) { showRidersList = !showRidersList }
            AdminKpiCard("Online Riders", "$onlineCount", "Tap Online", Modifier.weight(1f)) { showRidersList = true }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminKpiCard("Total Earning", "₹$totalEarning", "All-Time", Modifier.weight(1f)) {}
            AdminKpiCard("Today Earning", "₹$todayEarning", "Today", Modifier.weight(1f)) {}
        }

        Spacer(Modifier.height(10.dp))

        // Today's Summary
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.AdminCard),
            border = BorderStroke(1.5.dp, AppColors.AdminBlueBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("📊 Today's Summary", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Today Rides: 4807  |  Earning: ₹$todayEarning", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("All-Time Accepted Rides: 4807", color = Color(0xFFCBD5E1), fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Broadcast Message Box
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.AdminCard),
            border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("📣 Send Message to All Riders", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = messageInput,
                    onValueChange = { messageInput = it },
                    placeholder = { Text("Type your message here...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.AdminGoldBorder,
                        unfocusedBorderColor = AppColors.AdminBlueBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (messageInput.isNotBlank()) {
                            onSendBroadcast(messageInput)
                            messageInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.AdminGoldBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send Message", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Refer & Trial Settings
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.AdminCardDark),
            border = BorderStroke(1.dp, AppColors.AdminBlueBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("🎁 Refer & Trial Settings", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bonusInput,
                        onValueChange = { bonusInput = it.filter(Char::isDigit) },
                        label = { Text("Refer Bonus Days", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    Button(
                        onClick = { onUpdateBonusDays(bonusInput.toIntOrNull() ?: 5) },
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.AdminGoldBorder)
                    ) { Text("Save", color = Color.Black, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = trialInput,
                        onValueChange = { trialInput = it.filter(Char::isDigit) },
                        label = { Text("Free Trial Days", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                    )
                    Button(
                        onClick = { onUpdateTrialDays(trialInput.toIntOrNull() ?: 7) },
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.AdminGoldBorder)
                    ) { Text("Save", color = Color.Black, fontWeight = FontWeight.Bold) }
                }
            }
        }

        // Expandable Fleet Rider List
        AnimatedVisibility(visible = showRidersList) {
            Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fleet Riders Management", color = AppColors.AdminGoldBorder, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                for (rider in fleetRiders) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AppColors.AdminCard),
                        border = BorderStroke(1.dp, if (rider.isBlocked) AppColors.Red else AppColors.AdminBlueBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${rider.name} (${rider.vehicle})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("ID: ${rider.mobileId} • ${rider.validityDays}d left", color = AppColors.AdminGoldBorder, fontSize = 11.sp)
                                }
                                IconButton(onClick = { onCallRider(rider) }) {
                                    Icon(Icons.Default.Call, contentDescription = "Call", tint = AppColors.Green)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { onAdjustRiderValidity(rider.mobileId, 7) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("+7d", color = AppColors.Green, fontSize = 11.sp)
                                }
                                OutlinedButton(onClick = { onAdjustRiderValidity(rider.mobileId, -1) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("-1d", color = AppColors.Gold, fontSize = 11.sp)
                                }
                                OutlinedButton(onClick = { onToggleBlockRider(rider.mobileId) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text(if (rider.isBlocked) "Unblock" else "Block", color = AppColors.Red, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Switch to Rider Panel Button
        Button(
            onClick = onSwitchToRider,
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.AdminCard),
            border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Default.ElectricMoped, contentDescription = null, tint = AppColors.AdminGoldBorder)
            Spacer(Modifier.width(8.dp))
            Text("Switch to Rider Panel", color = Color.White, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(12.dp))

        // Footer Banner matching screenshot 1000224933.png
        Card(
            colors = CardDefaults.cardColors(containerColor = AppColors.AdminCardDark),
            border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(Icons.Default.TwoWheeler, contentDescription = null, tint = AppColors.AdminGoldBorder, modifier = Modifier.size(34.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Captain Smart Pro", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Surface(color = AppColors.AdminGoldBorder, shape = RoundedCornerShape(8.dp)) {
                        Text("★ Rider's Best Partner ★", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                Text("Ride Smart\nRide Safe", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
fun AdminKpiCard(title: String, value: String, footer: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AppColors.AdminCard),
        border = BorderStroke(1.5.dp, AppColors.AdminGoldBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(footer, color = AppColors.AdminGoldBorder, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ==================== 4. CALL DIALOG WITH AUTO-END (DN) ====================
@Composable
fun CallDialogWithAutoEnd(
    title: String,
    onEndCall: (String) -> Unit
) {
    var secondsLeft by remember { mutableStateOf(30) }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
        onEndCall("Call ended automatically (No Answer)")
    }

    Dialog(onDismissRequest = { onEndCall("Call Disconnected") }) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF141824)),
            border = BorderStroke(1.5.dp, AppColors.Gold),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(AppColors.Green.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, tint = AppColors.Green, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text("Ringing... Auto-End in ${secondsLeft}s if unanswered", color = AppColors.Gold, fontSize = 12.sp)
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = { onEndCall("Call Ended by User (DN)") },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Red),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("End Call (DN)", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
