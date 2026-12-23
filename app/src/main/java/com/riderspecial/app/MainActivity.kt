package com.riderspecial.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Blue + Gold + White Palette
private val BlueBg = Color(0xFF0F2A5E)
private val BlueCard = Color(0xFF183B7A)
private val BlueSoft = Color(0xFF234D9B)
private val GoldBright = Color(0xFFE5B83B)
private val GoldAccent = Color(0xFFFFD56B)
private val GoldBorder = Color(0xFFD4AF37)
private val TextWhite = Color(0xFFFFFFFF)
private val TextLightMuted = Color(0xFFDCE6FA)
private val GreenSave = Color(0xFF1E8E3E)
private val RedAlert = Color(0xFFD93025)

private const val EXTRA_OPEN_SCREEN = "csp_open_screen"
private const val EXTRA_TARGET_RIDER_KEY = "csp_target_rider_key"

data class RiderAccount(
    val id: String = "",
    val name: String = "",
    val phone: String = "",
    val vehicle: String = "Bike",
    val photoUri: String = "",
    val referredBy: String = "",
    val planExpiresAt: Long = 0L,
    val paymentStatus: String = "ACTIVE",
    val blocked: Boolean = false,
    val referBonusDays: Int = 5,
    val online: Boolean = true,
    val lastLat: Double = 27.4728,
    val lastLng: Double = 94.9120,
    val todayRides: Int = 0,
    val todayEarnings: Int = 0,
    val totalAllTimeRides: Int = 0,
    val totalAllTimeEarnings: Int = 0
)

data class RideRecord(
    val id: String = "",
    val platform: String = "Rapido",
    val pickupPlace: String = "Dibrugarh Town",
    val dropPlace: String = "AMCH",
    val pickupKm: Double = 0.0,
    val dropKm: Double = 0.0,
    val fare: Int = 0,
    val parcelMode: Boolean = false,
    val retryAttempts: Int = 1,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatItem(
    val id: String = "",
    val channel: String = "GROUP",
    val senderName: String = "Rider",
    val senderPhone: String = "",
    val senderVehicle: String = "Bike",
    val senderPhotoUri: String = "",
    val text: String = "",
    val translatedText: String = "",
    val mediaType: String = "TEXT",
    val mediaLabel: String = "",
    val mediaUri: String = "",
    val paymentPlanLabel: String = "",
    val paymentDays: Int = 30,
    val paymentStatus: String = "NONE",
    val isApology: Boolean = false,
    val fromAdmin: Boolean = false,
    val downloadable: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + 24L * 3600_000L
)

data class AppConfig(
    val upiId: String = "captain.smart@upi",
    val qrCodeUri: String = "",
    val price1M: Int = 49,
    val discount1M: Int = 0,
    val price2M: Int = 89,
    val discount2M: Int = 10,
    val price3M: Int = 129,
    val discount3M: Int = 20,
    val trialDays: Int = 1,
    val referBonusDays: Int = 5,
    val aboutText: String = "Captain Smart Pro • Dibrugarh Fleet Dispatcher",
    val pinnedNotice: String = "",
    val language: String = "English",
    val targetEarning: Int = 2000,
    val autoAcceptEnabled: Boolean = false,
    val openRideMode: Boolean = false,
    val aiHelpEnabled: Boolean = true,
    val aiHelpLeft: Int = 3,
    val pickupFilterOn: Boolean = false,
    val pickupKm: Double = 50.0,
    val dropFilterOn: Boolean = false,
    val dropKm: Double = 100.0,
    val minFareFilterOn: Boolean = false,
    val minFare: Int = 50,
    val onlyRapido: Boolean = true,
    val playSoundTts: Boolean = true,
    val parcelDefault: Boolean = false,
    val adminCallRecording: Boolean = true,
    val groupOnlyAdminCanSend: Boolean = false,
    val groupCallInviteActive: Boolean = false,
    val adminOnline: Boolean = true,
    val facebookUrl: String = "https://facebook.com",
    val whatsappUrl: String = "https://whatsapp.com",
    val telegramUrl: String = "https://t.me",
    val youtubeUrl: String = "https://youtube.com",
    val instagramUrl: String = "https://instagram.com",
    val twitterUrl: String = "https://x.com"
)

// Safe Firebase parsers to prevent CustomClassMapper String-to-Object crashes
private fun DataSnapshot.str(key: String, def: String = ""): String {
    val v = child(key).value
    return when (v) {
        is String -> v
        is Number -> v.toString()
        else -> def
    }
}

private fun DataSnapshot.longVal(key: String, def: Long = 0L): Long {
    val v = child(key).value
    return when (v) {
        is Long -> v
        is Int -> v.toLong()
        is Double -> v.toLong()
        is String -> v.toLongOrNull() ?: def
        else -> def
    }
}

private fun DataSnapshot.intVal(key: String, def: Int = 0): Int = longVal(key, def.toLong()).toInt()

private fun DataSnapshot.doubleVal(key: String, def: Double = 0.0): Double {
    val v = child(key).value
    return when (v) {
        is Double -> v
        is Float -> v.toDouble()
        is Long -> v.toDouble()
        is Int -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: def
        else -> def
    }
}

private fun DataSnapshot.boolVal(key: String, def: Boolean = false): Boolean {
    val v = child(key).value
    return when (v) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> def
    }
}

private fun parseRiderSafe(snap: DataSnapshot): RiderAccount? {
    if (snap.value !is Map<*, *>) return null
    return runCatching {
        RiderAccount(
            id = snap.str("id", snap.key ?: ""),
            name = snap.str("name"),
            phone = snap.str("phone", snap.key ?: ""),
            vehicle = snap.str("vehicle", "Bike").ifBlank { "Bike" },
            photoUri = snap.str("photoUri"),
            referredBy = snap.str("referredBy"),
            planExpiresAt = snap.longVal("planExpiresAt"),
            paymentStatus = snap.str("paymentStatus", "ACTIVE"),
            blocked = snap.boolVal("blocked"),
            referBonusDays = snap.intVal("referBonusDays", 5),
            online = snap.boolVal("online", true),
            lastLat = snap.doubleVal("lastLat", 27.4728),
            lastLng = snap.doubleVal("lastLng", 94.9120),
            todayRides = snap.intVal("todayRides"),
            todayEarnings = snap.intVal("todayEarnings"),
            totalAllTimeRides = snap.intVal("totalAllTimeRides"),
            totalAllTimeEarnings = snap.intVal("totalAllTimeEarnings")
        )
    }.getOrNull()
}

private fun parseRideSafe(snap: DataSnapshot): RideRecord? {
    if (snap.value !is Map<*, *>) return null
    return runCatching {
        RideRecord(
            id = snap.str("id", snap.key ?: ""),
            platform = snap.str("platform", "Rapido"),
            pickupPlace = snap.str("pickupPlace", "Dibrugarh Town"),
            dropPlace = snap.str("dropPlace", "AMCH"),
            pickupKm = snap.doubleVal("pickupKm"),
            dropKm = snap.doubleVal("dropKm"),
            fare = snap.intVal("fare"),
            parcelMode = snap.boolVal("parcelMode"),
            retryAttempts = snap.intVal("retryAttempts", 1),
            timestamp = snap.longVal("timestamp", System.currentTimeMillis())
        )
    }.getOrNull()
}

private fun parseChatSafe(snap: DataSnapshot): ChatItem? {
    if (snap.value !is Map<*, *>) return null
    return runCatching {
        val ts = snap.longVal("timestamp", System.currentTimeMillis())
        ChatItem(
            id = snap.str("id", snap.key ?: ""),
            channel = snap.str("channel", "GROUP"),
            senderName = snap.str("senderName", "Rider"),
            senderPhone = snap.str("senderPhone"),
            senderVehicle = snap.str("senderVehicle", "Bike"),
            senderPhotoUri = snap.str("senderPhotoUri"),
            text = snap.str("text"),
            translatedText = snap.str("translatedText"),
            mediaType = snap.str("mediaType", "TEXT"),
            mediaLabel = snap.str("mediaLabel"),
            mediaUri = snap.str("mediaUri"),
            paymentPlanLabel = snap.str("paymentPlanLabel"),
            paymentDays = snap.intVal("paymentDays", 30),
            paymentStatus = snap.str("paymentStatus", "NONE"),
            isApology = snap.boolVal("isApology"),
            fromAdmin = snap.boolVal("fromAdmin"),
            downloadable = snap.boolVal("downloadable", true),
            timestamp = ts,
            expiresAt = snap.longVal("expiresAt", ts + 24L * 3600_000L)
        )
    }.getOrNull()
}

private fun parseConfigSafe(snap: DataSnapshot, fallback: AppConfig): AppConfig {
    if (snap.value !is Map<*, *>) return fallback
    return runCatching {
        fallback.copy(
            upiId = snap.str("upiId", fallback.upiId),
            qrCodeUri = snap.str("qrCodeUri", fallback.qrCodeUri),
            price1M = snap.intVal("price1M", fallback.price1M),
            discount1M = snap.intVal("discount1M", fallback.discount1M),
            price2M = snap.intVal("price2M", fallback.price2M),
            discount2M = snap.intVal("discount2M", fallback.discount2M),
            price3M = snap.intVal("price3M", fallback.price3M),
            discount3M = snap.intVal("discount3M", fallback.discount3M),
            trialDays = snap.intVal("trialDays", fallback.trialDays),
            referBonusDays = snap.intVal("referBonusDays", fallback.referBonusDays),
            aboutText = snap.str("aboutText", fallback.aboutText),
            pinnedNotice = snap.str("pinnedNotice", fallback.pinnedNotice),
            language = snap.str("language", fallback.language),
            targetEarning = snap.intVal("targetEarning", fallback.targetEarning),
            autoAcceptEnabled = snap.boolVal("autoAcceptEnabled", fallback.autoAcceptEnabled),
            openRideMode = snap.boolVal("openRideMode", fallback.openRideMode),
            aiHelpEnabled = snap.boolVal("aiHelpEnabled", fallback.aiHelpEnabled),
            aiHelpLeft = snap.intVal("aiHelpLeft", fallback.aiHelpLeft),
            pickupFilterOn = snap.boolVal("pickupFilterOn", fallback.pickupFilterOn),
            pickupKm = snap.doubleVal("pickupKm", fallback.pickupKm),
            dropFilterOn = snap.boolVal("dropFilterOn", fallback.dropFilterOn),
            dropKm = snap.doubleVal("dropKm", fallback.dropKm),
            minFareFilterOn = snap.boolVal("minFareFilterOn", fallback.minFareFilterOn),
            minFare = snap.intVal("minFare", fallback.minFare),
            onlyRapido = snap.boolVal("onlyRapido", fallback.onlyRapido),
            playSoundTts = snap.boolVal("playSoundTts", fallback.playSoundTts),
            parcelDefault = snap.boolVal("parcelDefault", fallback.parcelDefault),
            adminCallRecording = snap.boolVal("adminCallRecording", fallback.adminCallRecording),
            groupOnlyAdminCanSend = snap.boolVal("groupOnlyAdminCanSend", fallback.groupOnlyAdminCanSend),
            groupCallInviteActive = snap.boolVal("groupCallInviteActive", fallback.groupCallInviteActive),
            adminOnline = snap.boolVal("adminOnline", fallback.adminOnline),
            facebookUrl = snap.str("facebookUrl", fallback.facebookUrl),
            whatsappUrl = snap.str("whatsappUrl", fallback.whatsappUrl),
            telegramUrl = snap.str("telegramUrl", fallback.telegramUrl),
            youtubeUrl = snap.str("youtubeUrl", fallback.youtubeUrl),
            instagramUrl = snap.str("instagramUrl", fallback.instagramUrl),
            twitterUrl = snap.str("twitterUrl", fallback.twitterUrl)
        )
    }.getOrElse { fallback }
}

private data class MainPlanQuote(
    val label: String,
    val daysToAdd: Int,
    val basePrice: Int,
    val discountPercent: Int,
    val finalPrice: Int
)

private fun buildMainPlanQuotes(cfg: AppConfig): List<MainPlanQuote> {
    fun calc(price: Int, off: Int): Int {
        val safeOff = off.coerceIn(0, 90)
        return (price.coerceAtLeast(0) * (100 - safeOff)) / 100
    }
    return listOf(
        MainPlanQuote("1 Month Plan", 30, cfg.price1M, cfg.discount1M, calc(cfg.price1M, cfg.discount1M)),
        MainPlanQuote("2 Month Plan", 60, cfg.price2M, cfg.discount2M, calc(cfg.price2M, cfg.discount2M)),
        MainPlanQuote("3 Month Plan", 90, cfg.price3M, cfg.discount3M, calc(cfg.price3M, cfg.discount3M))
    )
}

private fun isExpiredHours(timestampMs: Long, ttlHours: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (timestampMs <= 0L) return false
    return (nowMs - timestampMs) >= ttlHours.coerceAtLeast(1) * 3600_000L
}

private fun sanitizePhoneKey(phone: String, fallbackDeviceId: String): String {
    val digits = phone.filter { it.isDigit() }
    return if (digits.length >= 10) digits.takeLast(10) else fallbackDeviceId
}

private fun isRapidoName(platform: String): Boolean {
    val p = platform.trim().lowercase(Locale.ROOT)
    return p == "rapido" || p.contains("rapido")
}

private fun shouldAcceptRideByRules(
    pickupKm: Double, dropKm: Double, fareWithTip: Int,
    pickupOn: Boolean, maxPickupKm: Double, dropOn: Boolean, maxDropKm: Double,
    minFareOn: Boolean, minFare: Int
): Boolean {
    if (pickupOn && maxPickupKm > 0.0 && pickupKm > maxPickupKm) return false
    if (dropOn && maxDropKm > 0.0 && dropKm > maxDropKm) return false
    if (minFareOn && fareWithTip < minFare) return false
    return true
}

private fun tr(key: String, lang: String): String {
    return when (lang) {
        "Hindi" -> when (key) {
            "today_rides" -> "आज की राइड"
            "total_rides" -> "कुल राइड"
            "admin_call" -> "एडमिन कॉल"
            "group_chat" -> "कैप्टन स्मार्ट ग्रुप"
            "refer_earn" -> "रेफर और कमाएँ"
            "plans" -> "सब्सक्रिप्शन प्लान"
            "accessibility" -> "एक्सेसिबिलिटी"
            "battery" -> "बैटरी सेटिंग"
            "overlay" -> "ओवरले"
            "language" -> "भाषा"
            "live_chat" -> "लाइव चैट"
            "about" -> "ऐप के बारे में"
            "save_prefs" -> "सेटिंग सेव करें"
            "history" -> "12h हिस्ट्री"
            "back" -> "वापस"
            "send_proof" -> "प्रूफ़ भेजें"
            else -> key
        }
        "Assamese" -> when (key) {
            "today_rides" -> "আজিৰ ৰাইড"
            "total_rides" -> "মুঠ ৰাইড"
            "admin_call" -> "এডমিন কল"
            "group_chat" -> "কেপ্টেইন স্মাৰ্ট গ্ৰুপ"
            "refer_earn" -> "ৰেফাৰ আৰু উপাৰ্জন"
            "plans" -> "চাবস্ক্ৰিপশ্বন প্লেন"
            "save_prefs" -> "ছেটিং ছেভ কৰক"
            "history" -> "12h হিষ্টৰী"
            "back" -> "উভতি যাওক"
            "send_proof" -> "প্ৰুফ পঠিয়াওক"
            else -> key
        }
        "Bengali" -> when (key) {
            "today_rides" -> "আজকের রাইড"
            "total_rides" -> "মোট রাইড"
            "admin_call" -> "অ্যাডমিন কল"
            "group_chat" -> "ক্যাপ্টেন স্মার্ট গ্রুপ"
            "refer_earn" -> "রেফার ও আয়"
            "plans" -> "সাবস্ক্রিপশন প্ল্যান"
            "save_prefs" -> "সেটিংস সেভ করুন"
            "history" -> "12h হিস্ট্রি"
            "back" -> "পিছনে"
            "send_proof" -> "প্রুফ পাঠান"
            else -> key
        }
        else -> when (key) {
            "today_rides" -> "Today Rides"
            "total_rides" -> "Total Rides"
            "admin_call" -> "Admin Call"
            "group_chat" -> "Captain Smart Group"
            "refer_earn" -> "Refer & Earn"
            "plans" -> "Subscription Plan"
            "accessibility" -> "Accessibility"
            "battery" -> "Battery Settings"
            "overlay" -> "Overlay"
            "language" -> "Language"
            "live_chat" -> "Live Chat"
            "about" -> "About"
            "save_prefs" -> "SAVE RIDER PREFERENCES"
            "history" -> "12h Ride History"
            "back" -> "Back"
            "send_proof" -> "Send Proof"
            else -> key
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialScreen = intent?.getStringExtra(EXTRA_OPEN_SCREEN)
        val initialRiderKey = intent?.getStringExtra(EXTRA_TARGET_RIDER_KEY)
        setContent {
            CaptainSmartProApp(
                initialScreen = initialScreen,
                initialRiderKey = initialRiderKey,
                onCloseApp = { finishAffinity() }
            )
        }
    }
}

@Composable
private fun LocalUriPreview(uriString: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(uriString) {
        if (uriString.isBlank()) null
        else runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier.background(Brush.verticalGradient(listOf(BlueCard, BlueBg))), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.QrCode2, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(44.dp))
        }
    }
}

@Composable
private fun VehicleSculptedBadge(vehicle: String, photoUri: String = "", sizeDp: Int = 40, onClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val photoBitmap = remember(photoUri) {
        if (photoUri.isBlank()) null
        else runCatching { context.contentResolver.openInputStream(Uri.parse(photoUri))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    val icon: ImageVector = when (vehicle.lowercase(Locale.ROOT)) {
        "auto", "e-rickshaw" -> Icons.Default.ElectricRickshaw
        "cab", "car" -> Icons.Default.DirectionsCar
        "scooty", "ev scooty" -> Icons.Default.Moped
        else -> Icons.Default.TwoWheeler
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .shadow(6.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(BlueSoft, BlueBg)))
            .border(1.5.dp, GoldBorder, RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (photoBitmap != null) {
            Image(bitmap = photoBitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(icon, contentDescription = null, tint = GoldAccent, modifier = Modifier.size((sizeDp * 0.6f).dp))
        }
    }
}

@Composable
private fun SmallVehicleChip(vehicle: String) {
    val icon: ImageVector = when (vehicle.lowercase(Locale.ROOT)) {
        "auto", "e-rickshaw" -> Icons.Default.ElectricRickshaw
        "cab", "car" -> Icons.Default.DirectionsCar
        "scooty", "ev scooty" -> Icons.Default.Moped
        else -> Icons.Default.TwoWheeler
    }
    Surface(color = BlueSoft, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, GoldBorder)) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(13.dp))
            Text(vehicle, color = TextWhite, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun downloadUriToGallery(context: Context, uriString: String, mediaType: String): Uri? {
    if (uriString.isBlank()) return null
    val srcUri = Uri.parse(uriString)
    val isVideo = mediaType == "VIDEO"
    val isAudio = mediaType == "AUDIO"
    val ext = if (isVideo) "mp4" else if (isAudio) "m4a" else "jpg"
    val mime = if (isVideo) "video/mp4" else if (isAudio) "audio/mp4" else "image/jpeg"
    val name = "CSP_${mediaType}_${System.currentTimeMillis()}.$ext"
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rel = if (isVideo) Environment.DIRECTORY_MOVIES else if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_PICTURES
            val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$rel/CaptainSmartPro")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val outUri = context.contentResolver.insert(collection, values)
            if (outUri != null) {
                context.contentResolver.openInputStream(srcUri)?.use { inp ->
                    context.contentResolver.openOutputStream(outUri)?.use { out -> inp.copyTo(out) }
                }
                values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0); context.contentResolver.update(outUri, values, null, null)
            }
            outUri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "CaptainSmartPro")
            if (!dir.exists()) dir.mkdirs()
            val dst = File(dir, name)
            context.contentResolver.openInputStream(srcUri)?.use { inp -> dst.outputStream().use { inp.copyTo(it) } }
            Uri.fromFile(dst)
        }
    }.getOrNull()
}

private fun saveMediaToGallery(context: Context, tempFile: File, mime: String, prefix: String): Uri? {
    if (!tempFile.exists()) return null
    val ext = if (mime.startsWith("video")) "mp4" else "m4a"
    val name = "${prefix}_${System.currentTimeMillis()}.$ext"
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rel = if (mime.startsWith("video")) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$rel/CaptainSmartPro"); put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (mime.startsWith("video")) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val uri = context.contentResolver.insert(collection, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out -> tempFile.inputStream().use { it.copyTo(out) } }
                values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0); context.contentResolver.update(uri, values, null, null)
            }
            uri
        } else null
    }.getOrNull()
}

private fun pushSystemNotification(
    context: Context, title: String, body: String, notifId: Int,
    openScreen: String = "HOME", targetRiderKey: String = ""
) {
    runCatching {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "csp_alerts_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(channelId, "Captain Smart Pro Alerts", NotificationManager.IMPORTANCE_HIGH))
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SCREEN, openScreen); putExtra(EXTRA_TARGET_RIDER_KEY, targetRiderKey)
        }
        val pi = PendingIntent.getActivity(context, notifId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.sym_action_chat).setContentTitle(title).setContentText(body)
            .setContentIntent(pi).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        nm.notify(notifId, n)
    }
}

private fun openUpiPaymentChooser(context: Context, upiId: String, payeeName: String, amount: Int, note: String) {
    val cleanUpi = upiId.trim().ifBlank { "captain.smart@upi" }
    val uri = Uri.parse("upi://pay?pa=${Uri.encode(cleanUpi)}&pn=${Uri.encode(payeeName)}&am=${amount.coerceAtLeast(1)}&cu=INR&tn=${Uri.encode(note)}")
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "Pay with UPI")) }
        .onFailure { Toast.makeText(context, "Pay to $cleanUpi", Toast.LENGTH_LONG).show() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptainSmartProApp(
    initialScreen: String? = null,
    initialRiderKey: String? = null,
    onCloseApp: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("csp_prefs", Context.MODE_PRIVATE) }
    val db = remember { runCatching { FirebaseDatabase.getInstance().reference }.getOrNull() }
    val voiceManager = remember { WebRtcVoiceManager(context) }

    val deviceId = remember { Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_DEVICE" }
    val networkStatus = rememberNetworkStatus(context)
    val batteryPct = remember {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
    }

    val savedLang = prefs.getString("saved_language", "English") ?: "English"
    var config by remember { mutableStateOf(AppConfig(language = savedLang)) }
    var configDirtyUntil by remember { mutableStateOf(0L) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) tts?.language = Locale("en", "IN") }
        tts = engine
        onDispose { runCatching { engine.stop(); engine.shutdown() }; runCatching { voiceManager.release() } }
    }

    fun speak(msg: String) {
        if (config.playSoundTts) {
            runCatching {
                tts?.language = when (config.language) {
                    "Hindi" -> Locale("hi", "IN")
                    "Bengali" -> Locale("bn", "IN")
                    "Tamil" -> Locale("ta", "IN")
                    "Telugu" -> Locale("te", "IN")
                    "Kannada" -> Locale("kn", "IN")
                    "Malayalam" -> Locale("ml", "IN")
                    else -> Locale("en", "IN")
                }
                tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "csp_tts_${System.currentTimeMillis()}")
            }
        }
    }

    fun setLanguage(chosen: String) {
        config = config.copy(language = chosen)
        prefs.edit().putString("saved_language", chosen).apply()
        configDirtyUntil = System.currentTimeMillis() + 5000L
        db?.child("captain_smart_pro/config/language")?.setValue(chosen)
        speak("Language $chosen")
    }

    var roleMode by remember { mutableStateOf("RIDER") }
    val riderSetupDone = remember { prefs.getBoolean("rider_setup_done", false) }
    var activeScreen by remember { mutableStateOf(initialScreen ?: if (riderSetupDone) "HOME" else "ONBOARDING") }

    var riders by remember { mutableStateOf<List<RiderAccount>>(emptyList()) }
    var rides by remember { mutableStateOf<List<RideRecord>>(emptyList()) }
    var chats by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    var riderSearchQuery by remember { mutableStateOf("") }

    val savedName = prefs.getString("rider_name", "")?.trim().orEmpty()
    val savedPhone = prefs.getString("rider_phone", "")?.trim().orEmpty()
    val savedVehicle = prefs.getString("rider_vehicle", "")?.trim().orEmpty()
    val savedPhoto = prefs.getString("rider_photo_uri", "") ?: ""

    var currentRider by remember {
        mutableStateOf(RiderAccount(id = deviceId, name = savedName, phone = savedPhone, vehicle = savedVehicle.ifBlank { "Bike" }, photoUri = savedPhoto, planExpiresAt = prefs.getLong("plan_expires_at", 0L)))
    }

    var adminUnlocked by remember { mutableStateOf(false) }
    var adminPasswordPassed by remember { mutableStateOf(false) }
    var adminPinInput by remember { mutableStateOf("") }
    var adminWifeAnswer by remember { mutableStateOf("") }
    var failedAttempts by remember { mutableStateOf(prefs.getInt("failed_pin_count", 0)) }
    var suspendedUntil by remember { mutableStateOf(prefs.getLong("suspended_until", 0L)) }

    var autoAcceptOn by remember { mutableStateOf(prefs.getBoolean("auto_accept_on", false)) }
    var parcelModeOn by remember { mutableStateOf(prefs.getBoolean("parcel_on", false)) }
    var openRideMode by remember { mutableStateOf(prefs.getBoolean("open_ride_mode", false)) }
    var onlyRapidoOn by remember { mutableStateOf(prefs.getBoolean("only_rapido", true)) }

    var pickupFilterOn by remember { mutableStateOf(prefs.getBoolean("pickup_filter_on", false)) }
    var pickupKmInput by remember { mutableStateOf(prefs.getString("pickup_km", "50") ?: "50") }
    var dropFilterOn by remember { mutableStateOf(prefs.getBoolean("drop_filter_on", false)) }
    var dropKmInput by remember { mutableStateOf(prefs.getString("drop_km", "100") ?: "100") }
    var minFareFilterOn by remember { mutableStateOf(prefs.getBoolean("min_fare_filter_on", false)) }
    var minFareInput by remember { mutableStateOf(prefs.getString("min_fare", "50") ?: "50") }

    var nameInput by remember { mutableStateOf(currentRider.name) }
    var phoneInput by remember { mutableStateOf(currentRider.phone) }
    var vehicleInput by remember { mutableStateOf(savedVehicle.ifBlank { "Bike" }) }
    var photoInput by remember { mutableStateOf(savedPhoto) }
    var referrerInput by remember { mutableStateOf("") }

    var noticeInput by remember { mutableStateOf("") }
    var plan1MInput by remember { mutableStateOf(prefs.getInt("cfg_p1", 49).toString()) }
    var discount1MInput by remember { mutableStateOf(prefs.getInt("cfg_d1", 0).toString()) }
    var plan2MInput by remember { mutableStateOf(prefs.getInt("cfg_p2", 89).toString()) }
    var discount2MInput by remember { mutableStateOf(prefs.getInt("cfg_d2", 10).toString()) }
    var plan3MInput by remember { mutableStateOf(prefs.getInt("cfg_p3", 129).toString()) }
    var discount3MInput by remember { mutableStateOf(prefs.getInt("cfg_d3", 20).toString()) }
    var referBonusInput by remember { mutableStateOf(prefs.getInt("cfg_ref", 5).toString()) }
    var trialDaysInput by remember { mutableStateOf(prefs.getInt("cfg_trial", 1).toString()) }
    var upiInput by remember { mutableStateOf(prefs.getString("cfg_upi", "captain.smart@upi") ?: "captain.smart@upi") }
    var qrUriInput by remember { mutableStateOf(prefs.getString("saved_qr_uri", "") ?: "") }
    var aboutInput by remember { mutableStateOf(prefs.getString("cfg_about", config.aboutText) ?: config.aboutText) }
    var fbInput by remember { mutableStateOf(prefs.getString("cfg_fb", config.facebookUrl) ?: config.facebookUrl) }
    var waInput by remember { mutableStateOf(prefs.getString("cfg_wa", config.whatsappUrl) ?: config.whatsappUrl) }
    var tgInput by remember { mutableStateOf(prefs.getString("cfg_tg", config.telegramUrl) ?: config.telegramUrl) }
    var ytInput by remember { mutableStateOf(prefs.getString("cfg_yt", config.youtubeUrl) ?: config.youtubeUrl) }
    var igInput by remember { mutableStateOf(prefs.getString("cfg_ig", config.instagramUrl) ?: config.instagramUrl) }
    var xInput by remember { mutableStateOf(prefs.getString("cfg_x", config.twitterUrl) ?: config.twitterUrl) }

    var selectedPlanForProof by remember { mutableStateOf("1 Month Plan") }
    var selectedPlanDays by remember { mutableStateOf(30) }
    var selectedRiderForDialog by remember { mutableStateOf<RiderAccount?>(null) }
    var selectedChatRiderKey by remember { mutableStateOf(initialRiderKey.orEmpty()) }
    var riderListFilter by remember { mutableStateOf("ALL") }
    var menuExpanded by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showAdminPlanDialog by remember { mutableStateOf(false) }
    var showAdminSocialDialog by remember { mutableStateOf(false) }
    var showAdminReferDialog by remember { mutableStateOf(false) }
    var showAdminTrialDialog by remember { mutableStateOf(false) }
    var showAdminAboutDialog by remember { mutableStateOf(false) }

    var chatInput by remember { mutableStateOf("") }
    var pendingMediaType by remember { mutableStateOf("TEXT") }
    var pendingMediaLabel by remember { mutableStateOf("") }
    var pendingMediaUri by remember { mutableStateOf("") }
    var isRecordingMedia by remember { mutableStateOf(false) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var tempMediaFile by remember { mutableStateOf<File?>(null) }

    var activeCallRoomId by remember { mutableStateOf(sanitizePhoneKey(currentRider.phone, deviceId)) }
    var callState by remember { mutableStateOf("IDLE") }
    var callCallerRole by remember { mutableStateOf("RIDER") }
    var callSeconds by remember { mutableStateOf(0) }
    var speakerOn by remember { mutableStateOf(true) }
    var callMuted by remember { mutableStateOf(false) }
    var callRecordingActive by remember { mutableStateOf(false) }
    var ringtone by remember { mutableStateOf<Ringtone?>(null) }
    var groupCallJoined by remember { mutableStateOf(false) }

    val isBlockedRider = roleMode == "RIDER" && currentRider.blocked
    val hasActivePlan = currentRider.planExpiresAt > System.currentTimeMillis() && !currentRider.blocked
    val planExpiredForRider = roleMode == "RIDER" && currentRider.phone.isNotBlank() && !currentRider.blocked && !hasActivePlan
    val isSuspended1h = suspendedUntil > System.currentTimeMillis()
    val lang = config.language

    fun persistConfig(updated: AppConfig) {
        config = updated
        configDirtyUntil = System.currentTimeMillis() + 6000L
        prefs.edit()
            .putString("cfg_upi", updated.upiId).putString("saved_qr_uri", updated.qrCodeUri)
            .putInt("cfg_p1", updated.price1M).putInt("cfg_d1", updated.discount1M)
            .putInt("cfg_p2", updated.price2M).putInt("cfg_d2", updated.discount2M)
            .putInt("cfg_p3", updated.price3M).putInt("cfg_d3", updated.discount3M)
            .putInt("cfg_ref", updated.referBonusDays).putInt("cfg_trial", updated.trialDays)
            .putString("cfg_about", updated.aboutText).putString("saved_language", updated.language)
            .putString("cfg_fb", updated.facebookUrl).putString("cfg_wa", updated.whatsappUrl)
            .putString("cfg_tg", updated.telegramUrl).putString("cfg_yt", updated.youtubeUrl)
            .putString("cfg_ig", updated.instagramUrl).putString("cfg_x", updated.twitterUrl)
            .apply()
        db?.child("captain_smart_pro/config")?.setValue(updated)
    }

    fun syncAutoAcceptPrefs() {
        prefs.edit()
            .putBoolean("auto_accept_on", autoAcceptOn && hasActivePlan)
            .putBoolean("pickup_filter_on", pickupFilterOn).putString("pickup_km", pickupKmInput)
            .putBoolean("drop_filter_on", dropFilterOn).putString("drop_km", dropKmInput)
            .putBoolean("min_fare_filter_on", minFareFilterOn).putString("min_fare", minFareInput)
            .putBoolean("parcel_on", parcelModeOn).putBoolean("only_rapido", onlyRapidoOn)
            .apply()
    }

    fun startRingtone() {
        runCatching {
            if (ringtone?.isPlaying != true) {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)?.also { it.play() }
            }
        }
    }

    fun stopRingtone() { runCatching { ringtone?.stop() }; ringtone = null }

    fun syncLiveLocationOnce() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) {
                val key = sanitizePhoneKey(currentRider.phone, deviceId)
                currentRider = currentRider.copy(lastLat = loc.latitude, lastLng = loc.longitude, online = true)
                db?.child("captain_smart_pro/riders/$key/lastLat")?.setValue(loc.latitude)
                db?.child("captain_smart_pro/riders/$key/lastLng")?.setValue(loc.longitude)
                db?.child("captain_smart_pro/riders/$key/online")?.setValue(true)
            }
        }
    }

    val galleryProfileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            photoInput = uri.toString(); currentRider = currentRider.copy(photoUri = uri.toString())
            prefs.edit().putString("rider_photo_uri", uri.toString()).apply(); speak("Photo selected")
        }
    }

    val adminQrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val s = uri.toString(); qrUriInput = s
            persistConfig(config.copy(qrCodeUri = s))
            speak("QR code updated"); Toast.makeText(context, "QR scanner updated", Toast.LENGTH_SHORT).show()
        }
    }

    val chatMediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: ""
            pendingMediaType = if (mime.startsWith("video")) "VIDEO" else if (mime.startsWith("audio")) "AUDIO" else "PHOTO"
            pendingMediaLabel = uri.lastPathSegment ?: "media"; pendingMediaUri = uri.toString()
            speak("$pendingMediaType attached")
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { syncLiveLocationOnce() }

    fun cleanupExpiredRidesAndChatsOnly() {
        val now = System.currentTimeMillis()
        rides = rides.filter { !isExpiredHours(it.timestamp, 12, now) }
        chats = chats.filter { it.expiresAt > now }
        db?.child("captain_smart_pro/rides_12h")?.limitToLast(250)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    snapshot.children.forEach { if (isExpiredHours(it.longVal("timestamp"), 12, now)) it.ref.removeValue() }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        db?.child("captain_smart_pro/chats")?.limitToLast(300)?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    snapshot.children.forEach { val exp = it.longVal("expiresAt"); if (exp > 0L && now >= exp) it.ref.removeValue() }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    fun startCallRecorder() {
        if (!config.adminCallRecording || callRecordingActive) return
        runCatching {
            val f = File(context.cacheDir, "call_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            mr.setAudioSource(MediaRecorder.AudioSource.MIC); mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mr.setOutputFile(f.absolutePath); mr.prepare(); mr.start()
            mediaRecorder = mr; tempMediaFile = f; callRecordingActive = true
        }
    }

    fun stopCallRecorderAndSave() {
        if (!callRecordingActive) return
        runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
        mediaRecorder = null; callRecordingActive = false
        tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_CallRec"); it.delete() }
        tempMediaFile = null
    }

    fun startRingCall(roomId: String, callerRole: String) {
        activeCallRoomId = roomId; callCallerRole = callerRole; callState = "RINGING"; startRingtone()
        db?.child("captain_smart_pro/calls/$roomId")?.setValue(mapOf("state" to "RINGING", "callerRole" to callerRole, "updatedAt" to System.currentTimeMillis()))
        pushSystemNotification(context, "Incoming Call", "$callerRole ringing room $roomId", 3001, "CALL", roomId)
        speak("Calling"); activeScreen = "CALL"
    }

    fun adjustRiderDays(rider: RiderAccount, deltaDays: Int) {
        val rKey = sanitizePhoneKey(rider.phone, rider.id)
        val base = rider.planExpiresAt.coerceAtLeast(System.currentTimeMillis())
        val nextExp = (base + deltaDays * 24L * 3600_000L).coerceAtLeast(System.currentTimeMillis())
        db?.child("captain_smart_pro/riders/$rKey/planExpiresAt")?.setValue(nextExp)
        if (sanitizePhoneKey(currentRider.phone, deviceId) == rKey) {
            currentRider = currentRider.copy(planExpiresAt = nextExp)
            prefs.edit().putLong("plan_expires_at", nextExp).apply()
        }
        riders = riders.map { if (sanitizePhoneKey(it.phone, it.id) == rKey) it.copy(planExpiresAt = nextExp) else it }
        Toast.makeText(context, "Days updated (${if (deltaDays >= 0) "+$deltaDays" else deltaDays}d)", Toast.LENGTH_SHORT).show()
    }

    fun approveRiderPayment(rider: RiderAccount, daysToAdd: Int, chatId: String = "") {
        val rKey = sanitizePhoneKey(rider.phone, rider.id)
        val nextExp = rider.planExpiresAt.coerceAtLeast(System.currentTimeMillis()) + daysToAdd.coerceAtLeast(1) * 24L * 3600_000L
        db?.child("captain_smart_pro/riders/$rKey/planExpiresAt")?.setValue(nextExp)
        db?.child("captain_smart_pro/riders/$rKey/paymentStatus")?.setValue("APPROVED")
        db?.child("captain_smart_pro/riders/$rKey/blocked")?.setValue(false)
        if (chatId.isNotBlank()) { chats = chats.map { if (it.id == chatId) it.copy(paymentStatus = "APPROVED") else it }; db?.child("captain_smart_pro/chats/$chatId/paymentStatus")?.setValue("APPROVED") }
        pushSystemNotification(context, "Payment Approved", "${rider.name} plan active (+${daysToAdd}d)", 2080, "HOME", rKey)
        speak("Payment approved"); Toast.makeText(context, "Approved (+${daysToAdd}d)", Toast.LENGTH_SHORT).show()
    }

    fun rejectFakePayment(rider: RiderAccount, chatId: String = "") {
        val rKey = sanitizePhoneKey(rider.phone, rider.id)
        db?.child("captain_smart_pro/riders/$rKey/paymentStatus")?.setValue("REJECTED")
        if (chatId.isNotBlank()) { chats = chats.map { if (it.id == chatId) it.copy(paymentStatus = "REJECTED") else it }; db?.child("captain_smart_pro/chats/$chatId/paymentStatus")?.setValue("REJECTED") }
        pushSystemNotification(context, "Payment Cancelled", "Fake payment rejected for ${rider.name}", 2081, "DIRECT_CHAT", rKey)
        speak("Payment cancelled"); Toast.makeText(context, "Fake payment cancelled", Toast.LENGTH_SHORT).show()
    }

    val originalRideReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != "com.riderspecial.app.ACTION_RIDE_ACCEPTED") return
                if (!hasActivePlan || currentRider.blocked) return
                val verified = intent.getBooleanExtra("verified_original", false)
                val platform = intent.getStringExtra("platform") ?: "Rapido"
                if (!verified || (onlyRapidoOn && !isRapidoName(platform))) return

                val pickupKm = intent.getDoubleExtra("pickup_km", 0.0)
                val dropKm = intent.getDoubleExtra("drop_km", 0.0)
                val totalFare = intent.getIntExtra("fare", 0).coerceAtLeast(0) + intent.getIntExtra("tip", 0).coerceAtLeast(0)

                if (!shouldAcceptRideByRules(
                        pickupKm, dropKm, totalFare,
                        pickupFilterOn, pickupKmInput.toDoubleOrNull() ?: config.pickupKm,
                        dropFilterOn, dropKmInput.toDoubleOrNull() ?: config.dropKm,
                        minFareFilterOn, minFareInput.toIntOrNull() ?: config.minFare
                    )
                ) return

                val now = System.currentTimeMillis()
                val rec = RideRecord(
                    id = intent.getStringExtra("ride_id") ?: "orig_$now", platform = platform,
                    pickupPlace = intent.getStringExtra("pickup_place") ?: "Dibrugarh Town", dropPlace = intent.getStringExtra("drop_place") ?: "AMCH",
                    pickupKm = pickupKm, dropKm = dropKm, fare = totalFare,
                    parcelMode = intent.getBooleanExtra("parcel_mode", parcelModeOn),
                    retryAttempts = intent.getIntExtra("retry_attempts", 1), timestamp = now
                )
                rides = (listOf(rec) + rides).filter { !isExpiredHours(it.timestamp, 12, now) }
                currentRider = currentRider.copy(
                    todayRides = currentRider.todayRides + 1, todayEarnings = currentRider.todayEarnings + totalFare,
                    totalAllTimeRides = currentRider.totalAllTimeRides + 1, totalAllTimeEarnings = currentRider.totalAllTimeEarnings + totalFare
                )
                val key = sanitizePhoneKey(currentRider.phone, deviceId)
                db?.child("captain_smart_pro/rides_12h/${rec.id}")?.setValue(rec)
                db?.child("captain_smart_pro/riders/$key")?.setValue(currentRider)
                speak("Ride accepted, $totalFare rupees")
            }
        }
    }

    DisposableEffect(Unit) {
        val filter = IntentFilter("com.riderspecial.app.ACTION_RIDE_ACCEPTED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context.registerReceiver(originalRideReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") context.registerReceiver(originalRideReceiver, filter)
        onDispose { runCatching { context.unregisterReceiver(originalRideReceiver) } }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray()) else syncLiveLocationOnce()
        cleanupExpiredRidesAndChatsOnly()

        db?.child("captain_smart_pro/config")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    if (System.currentTimeMillis() < configDirtyUntil) return
                    val remote = parseConfigSafe(snapshot, config)
                    val lockedLang = prefs.getString("saved_language", remote.language) ?: remote.language
                    val lockedQr = remote.qrCodeUri.ifBlank { prefs.getString("saved_qr_uri", "") ?: "" }
                    config = remote.copy(language = lockedLang, qrCodeUri = lockedQr)
                    qrUriInput = lockedQr
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/riders")?.limitToLast(1000)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    val list = snapshot.children.mapNotNull { parseRiderSafe(it) }
                    riders = list
                    val myKey = sanitizePhoneKey(currentRider.phone, deviceId)
                    val match = list.firstOrNull { sanitizePhoneKey(it.phone, it.id) == myKey }
                    if (match != null) {
                        val mergedExpiry = maxOf(match.planExpiresAt, prefs.getLong("plan_expires_at", 0L))
                        currentRider = match.copy(planExpiresAt = mergedExpiry)
                        prefs.edit().putLong("plan_expires_at", mergedExpiry).putBoolean("rider_setup_done", true).apply()
                    }
                    if (selectedChatRiderKey.isNotBlank() && selectedRiderForDialog == null && roleMode == "ADMIN" && adminUnlocked) {
                        list.firstOrNull { sanitizePhoneKey(it.phone, it.id) == selectedChatRiderKey }?.let { selectedRiderForDialog = it; selectedChatRiderKey = "" }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/rides_12h")?.limitToLast(250)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    val now = System.currentTimeMillis()
                    rides = snapshot.children.mapNotNull { parseRideSafe(it) }.filter { !isExpiredHours(it.timestamp, 12, now) }.sortedByDescending { it.timestamp }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        db?.child("captain_smart_pro/chats")?.limitToLast(300)?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    val now = System.currentTimeMillis()
                    val fresh = snapshot.children.mapNotNull { parseChatSafe(it) }.filter { it.expiresAt > now }
                    fresh.lastOrNull()?.let { latest ->
                        if (latest.channel == "DIRECT" && !latest.fromAdmin && roleMode == "ADMIN") {
                            val tag = if (latest.isApology) "Apology" else if (latest.paymentPlanLabel.isNotBlank()) "Payment (${latest.paymentPlanLabel})" else "Message"
                            pushSystemNotification(context, "$tag • ${latest.senderName}", latest.text.ifBlank { "${latest.mediaType}: ${latest.mediaLabel}" }, 2001, "DIRECT_CHAT", sanitizePhoneKey(latest.senderPhone, ""))
                        }
                    }
                    chats = fresh.sortedBy { it.timestamp }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(activeCallRoomId) {
        if (activeCallRoomId.isBlank()) return@LaunchedEffect
        db?.child("captain_smart_pro/calls/$activeCallRoomId")?.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                runCatching {
                    val state = snapshot.str("state", "IDLE")
                    val caller = snapshot.str("callerRole", "RIDER")
                    callCallerRole = caller
                    when (state) {
                        "RINGING" -> { callState = "RINGING"; if (caller != roleMode) startRingtone() }
                        "CONNECTED" -> { stopRingtone(); callState = "CONNECTED"; CallForegroundService.start(context, "Captain Smart Pro Call", "Connected"); if (roleMode == "ADMIN") startCallRecorder() }
                        "ENDED", "DECLINED", "IDLE" -> { stopRingtone(); callState = "IDLE"; stopCallRecorderAndSave(); CallForegroundService.stop(context) }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    LaunchedEffect(callState) { callSeconds = 0; while (callState == "CONNECTED") { kotlinx.coroutines.delay(1000L); callSeconds += 1 } }
    DisposableEffect(Unit) { onDispose { stopRingtone(); runCatching { voiceManager.release() } } }

    LaunchedEffect(planExpiredForRider) {
        if (planExpiredForRider) {
            autoAcceptOn = false
            syncAutoAcceptPrefs()
        }
    }

    val remHours = ((currentRider.planExpiresAt - System.currentTimeMillis()) / 3600_000L).coerceAtLeast(0L)
    val badgeValidity = "${remHours / 24L}d ${remHours % 24L}h"

    val blueGoldScheme = darkColorScheme(
        primary = GoldBright, onPrimary = BlueBg, secondary = GoldAccent, onSecondary = BlueBg,
        background = BlueBg, onBackground = TextWhite, surface = BlueCard, onSurface = TextWhite
    )

    MaterialTheme(colorScheme = blueGoldScheme) {
        if (showLanguageDialog) {
            val indianLangs = listOf("English", "Hindi", "Assamese", "Bengali", "Marathi", "Tamil", "Telugu", "Kannada", "Malayalam", "Gujarati", "Punjabi", "Odia", "Urdu")
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false }, containerColor = BlueCard,
                title = { Text("Indian Languages", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        indianLangs.forEach { chosen ->
                            TextButton(onClick = { setLanguage(chosen); showLanguageDialog = false }) {
                                Text(if (chosen == config.language) "● $chosen" else chosen, color = if (chosen == config.language) GoldAccent else TextWhite)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text("CLOSE", color = GoldAccent) } }
            )
        }

        if (showAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAboutDialog = false }, containerColor = BlueCard,
                title = { Text(tr("about", lang), color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = { Text(config.aboutText, color = TextWhite, fontSize = 14.sp) },
                confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("CLOSE", color = GoldAccent) } }
            )
        }

        if (showAdminPlanDialog) {
            AlertDialog(
                onDismissRequest = { showAdminPlanDialog = false }, containerColor = BlueCard,
                title = { Text("Plan Prices, Discounts, UPI & QR", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = upiInput, onValueChange = { upiInput = it }, label = { Text("UPI ID", color = TextLightMuted) }, singleLine = true)
                        LocalUriPreview(qrUriInput, Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, GoldBorder, RoundedCornerShape(10.dp)))
                        OutlinedButton(onClick = { adminQrLauncher.launch("image/*") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.fillMaxWidth()) {
                            Text(if (qrUriInput.isNotBlank()) "Change QR Scanner" else "Upload QR Scanner", color = GoldAccent, fontSize = 11.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = plan1MInput, onValueChange = { plan1MInput = it }, label = { Text("1M ₹", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = discount1MInput, onValueChange = { discount1MInput = it }, label = { Text("1M %", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = plan2MInput, onValueChange = { plan2MInput = it }, label = { Text("2M ₹", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = discount2MInput, onValueChange = { discount2MInput = it }, label = { Text("2M %", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = plan3MInput, onValueChange = { plan3MInput = it }, label = { Text("3M ₹", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = discount3MInput, onValueChange = { discount3MInput = it }, label = { Text("3M %", color = TextLightMuted) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        persistConfig(
                            config.copy(
                                upiId = upiInput.trim().ifBlank { config.upiId }, qrCodeUri = qrUriInput,
                                price1M = plan1MInput.toIntOrNull() ?: config.price1M, discount1M = discount1MInput.toIntOrNull() ?: config.discount1M,
                                price2M = plan2MInput.toIntOrNull() ?: config.price2M, discount2M = discount2MInput.toIntOrNull() ?: config.discount2M,
                                price3M = plan3MInput.toIntOrNull() ?: config.price3M, discount3M = discount3MInput.toIntOrNull() ?: config.discount3M
                            )
                        )
                        showAdminPlanDialog = false; speak("Plans and QR saved"); Toast.makeText(context, "Plans & QR updated", Toast.LENGTH_SHORT).show()
                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("SAVE", fontWeight = FontWeight.Bold) }
                },
                dismissButton = { TextButton(onClick = { showAdminPlanDialog = false }) { Text("CANCEL", color = TextLightMuted) } }
            )
        }

        if (showAdminSocialDialog) {
            AlertDialog(
                onDismissRequest = { showAdminSocialDialog = false }, containerColor = BlueCard,
                title = { Text("Edit Social Media Links", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = fbInput, onValueChange = { fbInput = it }, label = { Text("Facebook URL", color = TextLightMuted) }, singleLine = true)
                        OutlinedTextField(value = waInput, onValueChange = { waInput = it }, label = { Text("WhatsApp URL", color = TextLightMuted) }, singleLine = true)
                        OutlinedTextField(value = tgInput, onValueChange = { tgInput = it }, label = { Text("Telegram URL", color = TextLightMuted) }, singleLine = true)
                        OutlinedTextField(value = ytInput, onValueChange = { ytInput = it }, label = { Text("YouTube URL", color = TextLightMuted) }, singleLine = true)
                        OutlinedTextField(value = igInput, onValueChange = { igInput = it }, label = { Text("Instagram URL", color = TextLightMuted) }, singleLine = true)
                        OutlinedTextField(value = xInput, onValueChange = { xInput = it }, label = { Text("Twitter / X URL", color = TextLightMuted) }, singleLine = true)
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        persistConfig(
                            config.copy(
                                facebookUrl = fbInput.trim().ifBlank { config.facebookUrl }, whatsappUrl = waInput.trim().ifBlank { config.whatsappUrl },
                                telegramUrl = tgInput.trim().ifBlank { config.telegramUrl }, youtubeUrl = ytInput.trim().ifBlank { config.youtubeUrl },
                                instagramUrl = igInput.trim().ifBlank { config.instagramUrl }, twitterUrl = xInput.trim().ifBlank { config.twitterUrl }
                            )
                        )
                        showAdminSocialDialog = false; speak("Social links updated")
                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("SAVE", fontWeight = FontWeight.Bold) }
                }
            )
        }

        if (showAdminReferDialog) {
            AlertDialog(
                onDismissRequest = { showAdminReferDialog = false }, containerColor = BlueCard,
                title = { Text("Refer & Earn Settings", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = { OutlinedTextField(value = referBonusInput, onValueChange = { referBonusInput = it }, label = { Text("Bonus Days (New & Referrer)", color = TextLightMuted) }, singleLine = true) },
                confirmButton = {
                    Button(onClick = {
                        persistConfig(config.copy(referBonusDays = referBonusInput.toIntOrNull() ?: config.referBonusDays))
                        showAdminReferDialog = false; speak("Referral bonus saved")
                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("SAVE", fontWeight = FontWeight.Bold) }
                }
            )
        }

        if (showAdminTrialDialog) {
            AlertDialog(
                onDismissRequest = { showAdminTrialDialog = false }, containerColor = BlueCard,
                title = { Text("Free Trial Days", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = { OutlinedTextField(value = trialDaysInput, onValueChange = { trialDaysInput = it }, label = { Text("Trial Days", color = TextLightMuted) }, singleLine = true) },
                confirmButton = {
                    Button(onClick = {
                        persistConfig(config.copy(trialDays = trialDaysInput.toIntOrNull() ?: config.trialDays))
                        showAdminTrialDialog = false; speak("Free trial saved")
                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("SAVE", fontWeight = FontWeight.Bold) }
                }
            )
        }

        if (showAdminAboutDialog) {
            AlertDialog(
                onDismissRequest = { showAdminAboutDialog = false }, containerColor = BlueCard,
                title = { Text("Edit About Text", color = GoldAccent, fontWeight = FontWeight.Bold) },
                text = { OutlinedTextField(value = aboutInput, onValueChange = { aboutInput = it }, label = { Text("About Text (Visible to All Riders)", color = TextLightMuted) }) },
                confirmButton = {
                    Button(onClick = {
                        persistConfig(config.copy(aboutText = aboutInput.trim().ifBlank { config.aboutText }))
                        showAdminAboutDialog = false; speak("About text updated")
                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("SAVE", fontWeight = FontWeight.Bold) }
                }
            )
        }

        if (callState == "RINGING" && callCallerRole != roleMode) {
            AlertDialog(
                onDismissRequest = {}, containerColor = BlueSoft,
                title = { Text("Incoming Call from $callCallerRole", color = GoldAccent, fontWeight = FontWeight.ExtraBold) },
                text = { Text("Room: $activeCallRoomId", color = TextWhite) },
                confirmButton = {
                    Button(onClick = {
                        stopRingtone(); db?.child("captain_smart_pro/calls/$activeCallRoomId/state")?.setValue("CONNECTED")
                        callState = "CONNECTED"; CallForegroundService.start(context, "Captain Smart Pro Call", "Connected")
                        if (roleMode == "ADMIN") startCallRecorder(); speak("Call connected"); activeScreen = "CALL"
                    }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite)) { Text("ACCEPT") }
                },
                dismissButton = {
                    Button(onClick = {
                        stopRingtone(); db?.child("captain_smart_pro/calls/$activeCallRoomId/state")?.setValue("DECLINED")
                        callState = "IDLE"; speak("Call declined")
                    }, colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = TextWhite)) { Text("DECLINE") }
                }
            )
        }

        selectedRiderForDialog?.let { r ->
            val rKey = sanitizePhoneKey(r.phone, r.id)
            val dLeft = ((r.planExpiresAt - System.currentTimeMillis()) / (24L * 3600_000L)).coerceAtLeast(0L)
            var directMsg by remember(rKey) { mutableStateOf("") }
            var customDaysInput by remember(rKey) { mutableStateOf("30") }
            AlertDialog(
                onDismissRequest = { selectedRiderForDialog = null }, containerColor = BlueCard,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VehicleSculptedBadge(r.vehicle, r.photoUri, 36)
                        Column {
                            Text(r.name, color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("ID: ${r.phone} • ${dLeft}d left", color = TextLightMuted, fontSize = 11.sp)
                        }
                    }
                },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            SmallVehicleChip(r.vehicle)
                            Text(if (r.blocked) "BLOCKED" else if (r.online) "● Online" else "● Offline", color = if (r.blocked) RedAlert else if (r.online) GoldAccent else TextLightMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("GPS: ${r.lastLat}, ${r.lastLng}", color = GoldAccent, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { selectedRiderForDialog = null; startRingCall(rKey, "ADMIN") }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.weight(1f)) { Text("Ring", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${r.lastLat},${r.lastLng}?q=${r.lastLat},${r.lastLng}"))) }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) { Text("Track GPS", color = TextWhite, fontSize = 11.sp) }
                        }
                        Text("Adjust Validity Days (Increase / Decrease):", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { adjustRiderDays(r, -7); selectedRiderForDialog = null }, border = BorderStroke(1.dp, RedAlert), modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("-7d", color = TextWhite, fontSize = 10.sp) }
                            OutlinedButton(onClick = { adjustRiderDays(r, -1); selectedRiderForDialog = null }, border = BorderStroke(1.dp, RedAlert), modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("-1d", color = TextWhite, fontSize = 10.sp) }
                            OutlinedButton(onClick = { adjustRiderDays(r, 1); selectedRiderForDialog = null }, border = BorderStroke(1.dp, GreenSave), modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("+1d", color = TextWhite, fontSize = 10.sp) }
                            OutlinedButton(onClick = { adjustRiderDays(r, 30); selectedRiderForDialog = null }, border = BorderStroke(1.dp, GreenSave), modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("+30d", color = TextWhite, fontSize = 10.sp) }
                        }
                        OutlinedTextField(value = customDaysInput, onValueChange = { customDaysInput = it }, label = { Text("Custom Days (+ or -)", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { approveRiderPayment(r, customDaysInput.toIntOrNull() ?: 30); selectedRiderForDialog = null }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Approve", fontSize = 10.sp) }
                            Button(onClick = { rejectFakePayment(r); selectedRiderForDialog = null }, colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Fake Cancel", fontSize = 10.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = {
                                val nextBlock = !r.blocked
                                db?.child("captain_smart_pro/riders/$rKey/blocked")?.setValue(nextBlock)
                                speak(if (nextBlock) "Rider blocked" else "Rider unblocked"); selectedRiderForDialog = null
                            }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) { Text(if (r.blocked) "Unblock" else "Block", color = GoldAccent, fontSize = 10.sp) }
                            OutlinedButton(onClick = {
                                db?.child("captain_smart_pro/riders/$rKey")?.removeValue()
                                riders = riders.filterNot { sanitizePhoneKey(it.phone, it.id) == rKey }
                                speak("Account deleted"); Toast.makeText(context, "Rider deleted. Can join fresh.", Toast.LENGTH_SHORT).show()
                                selectedRiderForDialog = null
                            }, border = BorderStroke(1.dp, RedAlert), modifier = Modifier.weight(1f)) { Text("Delete ID", color = RedAlert, fontSize = 10.sp) }
                        }
                        OutlinedTextField(value = directMsg, onValueChange = { directMsg = it }, placeholder = { Text("Send message...", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = {
                            if (directMsg.isNotBlank()) {
                                val now = System.currentTimeMillis()
                                val item = ChatItem(id = "d_$now", channel = "DIRECT", senderName = "Admin", senderPhone = r.phone, text = directMsg.trim(), fromAdmin = true, timestamp = now, expiresAt = now + 12L * 3600_000L)
                                db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item); directMsg = ""; speak("Message sent")
                            }
                        }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.fillMaxWidth()) { Text("Send Message", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                },
                confirmButton = { TextButton(onClick = { selectedRiderForDialog = null }) { Text("CLOSE", color = GoldAccent) } }
            )
        }

        Scaffold(containerColor = BlueBg) { pad ->
            Column(
                modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 8.dp, vertical = 6.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (callState == "CONNECTED" && activeScreen != "CALL") {
                    Card(colors = CardDefaults.cardColors(containerColor = GreenSave), border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.fillMaxWidth().clickable { activeScreen = "CALL" }) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("● Call Active ${String.format("%02d:%02d", callSeconds / 60, callSeconds % 60)}", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("END", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                stopRingtone(); callState = "IDLE"; db?.child("captain_smart_pro/calls/$activeCallRoomId/state")?.setValue("ENDED")
                                stopCallRecorderAndSave(); CallForegroundService.stop(context); speak("Call ended")
                            })
                        }
                    }
                }

                // Header
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = BlueCard, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.5.dp, GoldBorder),
                        modifier = Modifier.shadow(3.dp, RoundedCornerShape(10.dp)).clickable {
                            roleMode = if (roleMode == "ADMIN") "RIDER" else "ADMIN"
                            activeScreen = "HOME"
                            speak(if (roleMode == "ADMIN") "Admin panel" else "Rider panel")
                        }
                    ) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, null, tint = GoldAccent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp)); Text("ADMIN", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (roleMode == "RIDER") {
                        VehicleSculptedBadge(currentRider.vehicle, currentRider.photoUri, 38) { activeScreen = "ONBOARDING" }
                        Column(Modifier.weight(1f)) {
                            Text("Captain Smart Pro", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
                            Text("${currentRider.name.ifBlank { "New Rider" }} • ID:${currentRider.phone.ifBlank { "-" }} • $badgeValidity", color = TextWhite, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (config.adminOnline) "● Admin Online" else "● Admin Offline", color = if (config.adminOnline) GoldAccent else RedAlert, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Surface(color = BlueCard, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.clickable { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, null, tint = GoldAccent, modifier = Modifier.padding(8.dp))
                        }
                    } else {
                        Column(Modifier.weight(1f)) {
                            Text("Captain Smart Pro", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
                            Text(if (config.adminOnline) "● Admin Online • $networkStatus" else "● Admin Offline • $networkStatus", color = if (config.adminOnline) GoldAccent else RedAlert, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            color = if (callState == "IDLE") BlueCard else RedAlert, shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, GoldBorder),
                            modifier = Modifier.clickable {
                                if (callState == "IDLE") {
                                    val nextOnline = !config.adminOnline
                                    config = config.copy(adminOnline = nextOnline); configDirtyUntil = System.currentTimeMillis() + 6000L
                                    db?.child("captain_smart_pro/config/adminOnline")?.setValue(nextOnline)
                                    speak(if (nextOnline) "Admin online" else "Admin offline")
                                } else {
                                    stopRingtone(); callState = "IDLE"; db?.child("captain_smart_pro/calls/$activeCallRoomId/state")?.setValue("ENDED")
                                    stopCallRecorderAndSave(); CallForegroundService.stop(context); speak("Call disconnected")
                                }
                            }
                        ) {
                            Text(if (callState != "IDLE") "CALL OFF" else if (config.adminOnline) "ONLINE" else "OFFLINE", color = TextWhite, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp))
                        }
                        Surface(color = BlueCard, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.clickable { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, null, tint = GoldAccent, modifier = Modifier.padding(8.dp))
                        }
                    }

                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = BlueCard) {
                        if (roleMode == "ADMIN" && adminUnlocked) {
                            DropdownMenuItem(text = { Text("👥 ${tr("group_chat", lang)}", color = GoldAccent) }, onClick = { menuExpanded = false; activeScreen = "GROUP_24H" })
                            DropdownMenuItem(text = { Text("💳 Subscription & Riders", color = TextWhite) }, onClick = { menuExpanded = false; riderListFilter = "ALL"; activeScreen = "RIDER_LIST" })
                            DropdownMenuItem(text = { Text("🏷️ Plans, Discounts, UPI & QR", color = TextWhite) }, onClick = { menuExpanded = false; showAdminPlanDialog = true })
                            DropdownMenuItem(text = { Text("🔗 Social Media Links", color = TextWhite) }, onClick = { menuExpanded = false; showAdminSocialDialog = true })
                            DropdownMenuItem(text = { Text("🎁 Refer & Earn Settings", color = TextWhite) }, onClick = { menuExpanded = false; showAdminReferDialog = true })
                            DropdownMenuItem(text = { Text("⏳ Free Trial Days", color = TextWhite) }, onClick = { menuExpanded = false; showAdminTrialDialog = true })
                            DropdownMenuItem(text = { Text("✏️ Edit About Text", color = TextWhite) }, onClick = { menuExpanded = false; showAdminAboutDialog = true })
                            DropdownMenuItem(text = { Text("💬 ${tr("live_chat", lang)}", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "DIRECT_CHAT" })
                            DropdownMenuItem(text = { Text("🌐 ${tr("language", lang)} ($lang)", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                            DropdownMenuItem(text = { Text("🏍️ Rider Panel", color = GoldAccent) }, onClick = { menuExpanded = false; roleMode = "RIDER"; activeScreen = "HOME" })
                        } else if (roleMode == "RIDER") {
                            DropdownMenuItem(text = { Text("👤 My Profile / Login", color = GoldAccent) }, onClick = { menuExpanded = false; activeScreen = "ONBOARDING" })
                            DropdownMenuItem(text = { Text("🏷️ ${tr("plans", lang)} & QR", color = GoldAccent) }, onClick = { menuExpanded = false; activeScreen = "PLANS" })
                            DropdownMenuItem(text = { Text("💬 ${tr("live_chat", lang)}", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "DIRECT_CHAT" })
                            DropdownMenuItem(text = { Text("👥 ${tr("group_chat", lang)}", color = GoldAccent) }, onClick = { menuExpanded = false; activeScreen = "GROUP_24H" })
                            DropdownMenuItem(text = { Text("📞 ${tr("admin_call", lang)}", color = TextWhite) }, onClick = { menuExpanded = false; startRingCall(sanitizePhoneKey(currentRider.phone, deviceId), "RIDER") })
                            DropdownMenuItem(text = { Text("🎁 ${tr("refer_earn", lang)} (+${config.referBonusDays}d)", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "REFER" })
                            DropdownMenuItem(text = { Text("📜 ${tr("history", lang)}", color = TextWhite) }, onClick = { menuExpanded = false; activeScreen = "HISTORY" })
                            DropdownMenuItem(text = { Text("🌐 ${tr("language", lang)} ($lang)", color = TextWhite) }, onClick = { menuExpanded = false; showLanguageDialog = true })
                            DropdownMenuItem(text = { Text("ℹ️ ${tr("about", lang)}", color = TextWhite) }, onClick = { menuExpanded = false; showAboutDialog = true })
                        }
                    }
                }

                if (config.pinnedNotice.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(config.pinnedNotice, color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (roleMode == "ADMIN" && adminUnlocked) {
                                IconButton(onClick = { config = config.copy(pinnedNotice = ""); db?.child("captain_smart_pro/config/pinnedNotice")?.setValue("") }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Close, null, tint = GoldAccent, modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                }

                if (planExpiredForRider && activeScreen == "HOME") {
                    Card(colors = CardDefaults.cardColors(containerColor = RedAlert), border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.fillMaxWidth().clickable { activeScreen = "PLANS" }) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Validity expired ($badgeValidity). Tap to recharge.", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("RECHARGE", color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                if (activeScreen != "HOME" && !isBlockedRider) {
                    OutlinedButton(onClick = { activeScreen = "HOME"; speak("Home") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.height(36.dp)) {
                        Icon(Icons.Default.ArrowBack, null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp)); Text(tr("back", lang), color = TextWhite, fontSize = 12.sp)
                    }
                }

                when {
                    roleMode == "ADMIN" && !adminUnlocked -> {
                        if (isSuspended1h) {
                            val minsLeft = ((suspendedUntil - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                            Card(colors = CardDefaults.cardColors(containerColor = RedAlert), border = BorderStroke(1.dp, GoldBorder)) {
                                Text("Suspended for 1 hour ($minsLeft min left) due to 7 wrong password attempts.", color = TextWhite, modifier = Modifier.padding(14.dp))
                            }
                        } else if (!adminPasswordPassed) {
                            Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Admin Password", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    OutlinedTextField(value = adminPinInput, onValueChange = { adminPinInput = it }, label = { Text("Enter Password", color = TextLightMuted) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Button(onClick = {
                                        if (adminPinInput.trim() == "dinakeot1990") {
                                            failedAttempts = 0; prefs.edit().putInt("failed_pin_count", 0).apply(); adminPinInput = ""
                                            if (prefs.getBoolean("admin_dev_$deviceId", false)) { adminUnlocked = true; speak("Admin unlocked") } else adminPasswordPassed = true
                                        } else {
                                            failedAttempts += 1; prefs.edit().putInt("failed_pin_count", failedAttempts).apply()
                                            if (failedAttempts >= 7) { suspendedUntil = System.currentTimeMillis() + 3600_000L; prefs.edit().putLong("suspended_until", suspendedUntil).apply() }
                                            speak("Wrong password"); Toast.makeText(context, "Wrong password ($failedAttempts/7)", Toast.LENGTH_SHORT).show()
                                        }
                                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.fillMaxWidth()) { Text("CONTINUE", fontWeight = FontWeight.Bold) }
                                }
                            }
                        } else {
                            Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("New Device Verification", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    Text("What is your wife name?", color = TextWhite)
                                    OutlinedTextField(value = adminWifeAnswer, onValueChange = { adminWifeAnswer = it }, label = { Text("Answer", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Button(onClick = {
                                        if (adminWifeAnswer.trim().equals("Bobita Gowala Keot", ignoreCase = true)) {
                                            prefs.edit().putBoolean("admin_dev_$deviceId", true).apply(); adminWifeAnswer = ""; adminPasswordPassed = false; adminUnlocked = true; speak("Admin verified")
                                        } else { speak("Incorrect answer"); Toast.makeText(context, "Incorrect answer", Toast.LENGTH_SHORT).show() }
                                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.fillMaxWidth()) { Text("VERIFY & OPEN ADMIN", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }

                    isBlockedRider -> {
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.5.dp, RedAlert)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Account Blocked by Admin", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                Text("Send an apology with photo, video, audio recording, or message. Admin will review and unblock your account.", color = TextWhite, fontSize = 12.sp)
                                ChatComposer(
                                    context = context, channel = "DIRECT", ttlHours = 24,
                                    senderName = currentRider.name.ifBlank { "Rider" }, senderPhone = currentRider.phone,
                                    senderVehicle = currentRider.vehicle, senderPhotoUri = currentRider.photoUri,
                                    fromAdmin = false, paymentPlanLabel = "APOLOGY_UNBLOCK", paymentDays = 0, isApology = true,
                                    chatInput = chatInput, onInput = { chatInput = it }, mediaType = pendingMediaType,
                                    mediaLabel = pendingMediaLabel, mediaUri = pendingMediaUri,
                                    onPickMedia = { chatMediaLauncher.launch("*/*") }, isRecording = isRecordingMedia,
                                    onToggleRecord = {
                                        if (!isRecordingMedia) {
                                            runCatching {
                                                val f = File(context.cacheDir, "apology_${System.currentTimeMillis()}.m4a")
                                                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                                mr.setAudioSource(MediaRecorder.AudioSource.MIC); mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mr.setOutputFile(f.absolutePath); mr.prepare(); mr.start()
                                                mediaRecorder = mr; tempMediaFile = f; isRecordingMedia = true; pendingMediaType = "AUDIO"; pendingMediaLabel = f.name; speak("Recording apology")
                                            }
                                        } else {
                                            runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
                                            mediaRecorder = null; isRecordingMedia = false
                                            tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_Apology")?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name; pendingMediaUri = u.toString() } }
                                        }
                                    },
                                    onSend = { item ->
                                        chats = chats + item; db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item)
                                        pushSystemNotification(context, "Apology • ${currentRider.name}", item.text.ifBlank { item.mediaType }, 2095, "DIRECT_CHAT", sanitizePhoneKey(currentRider.phone, deviceId))
                                        chatInput = ""; pendingMediaType = "TEXT"; pendingMediaLabel = ""; pendingMediaUri = ""; speak("Apology sent")
                                    }
                                )
                            }
                        }
                    }

                    activeScreen == "ONBOARDING" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.shadow(4.dp, RoundedCornerShape(12.dp))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Text("Rider Profile / Login (Mobile Number = ID)", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Box(
                                    modifier = Modifier.size(64.dp).align(Alignment.CenterHorizontally).clip(CircleShape)
                                        .background(BlueSoft).border(2.dp, if (photoInput.isNotBlank()) GreenSave else GoldBorder, CircleShape)
                                        .clickable { galleryProfileLauncher.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) { Icon(if (photoInput.isNotBlank()) Icons.Default.CheckCircle else Icons.Default.AddAPhoto, null, tint = GoldAccent, modifier = Modifier.size(28.dp)) }
                                OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Full Name *", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = phoneInput, onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() }.take(10) }, label = { Text("10-Digit Mobile Number (ID) *", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = referrerInput, onValueChange = { referrerInput = it.filter { ch -> ch.isDigit() }.take(10) }, label = { Text("Referrer Mobile (Optional +${config.referBonusDays}d)", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("Bike", "Scooty", "EV Scooty", "Auto", "E-Rickshaw", "Cab").forEach { v ->
                                        val selected = vehicleInput == v
                                        Surface(color = if (selected) GoldBright else BlueSoft, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.5.dp, if (selected) GoldAccent else GoldBorder), modifier = Modifier.clickable { vehicleInput = v; speak(v) }) {
                                            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                VehicleSculptedBadge(v, "", 24)
                                                Text(v, color = if (selected) BlueBg else TextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                                Button(onClick = {
                                    val cleanName = nameInput.trim(); val cleanPhone = phoneInput.filter { it.isDigit() }
                                    val existing = riders.firstOrNull { sanitizePhoneKey(it.phone, it.id) == cleanPhone }
                                    when {
                                        cleanName.length < 2 -> { speak("Enter your name"); Toast.makeText(context, "Name is required", Toast.LENGTH_SHORT).show() }
                                        cleanPhone.length != 10 -> { speak("Enter valid mobile number"); Toast.makeText(context, "10-digit mobile number is required", Toast.LENGTH_SHORT).show() }
                                        else -> {
                                            val refKey = sanitizePhoneKey(referrerInput, "")
                                            val bonusMs = if (existing == null && refKey.isNotBlank() && refKey != cleanPhone) config.referBonusDays.coerceAtLeast(0) * 24L * 3600_000L else 0L
                                            val trialMs = if (existing == null) config.trialDays.coerceAtLeast(0) * 24L * 3600_000L else 0L
                                            val restoredExpiry = maxOf(existing?.planExpiresAt ?: 0L, prefs.getLong("plan_expires_at", 0L))
                                            val finalExpiry = if (existing == null) System.currentTimeMillis() + trialMs + bonusMs else restoredExpiry
                                            val updated = (existing ?: currentRider).copy(
                                                id = deviceId, name = cleanName, phone = cleanPhone,
                                                vehicle = vehicleInput.ifBlank { existing?.vehicle ?: "Bike" },
                                                photoUri = photoInput.ifBlank { existing?.photoUri ?: "" },
                                                referredBy = refKey.ifBlank { existing?.referredBy ?: "" },
                                                planExpiresAt = finalExpiry, blocked = existing?.blocked ?: false, online = true
                                            )
                                            currentRider = updated
                                            riders = riders.filterNot { sanitizePhoneKey(it.phone, it.id) == cleanPhone } + updated
                                            prefs.edit().putString("rider_name", updated.name).putString("rider_phone", updated.phone).putString("rider_vehicle", updated.vehicle).putString("rider_photo_uri", updated.photoUri).putLong("plan_expires_at", updated.planExpiresAt).putBoolean("rider_setup_done", true).apply()
                                            db?.child("captain_smart_pro/riders/$cleanPhone")?.setValue(updated)
                                            if (bonusMs > 0L) {
                                                riders.firstOrNull { sanitizePhoneKey(it.phone, it.id) == refKey }?.let { refRider ->
                                                    db?.child("captain_smart_pro/riders/$refKey/planExpiresAt")?.setValue(refRider.planExpiresAt.coerceAtLeast(System.currentTimeMillis()) + bonusMs)
                                                }
                                            }
                                            syncLiveLocationOnce(); speak("Account opened"); activeScreen = "HOME"
                                        }
                                    }
                                }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.fillMaxWidth()) { Text("SAVE & OPEN APP", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }

                    activeScreen == "PLANS" -> {
                        val quotes = buildMainPlanQuotes(config)
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.shadow(4.dp, RoundedCornerShape(12.dp))) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (planExpiredForRider) "Subscription Expired — Recharge Needed" else "${tr("plans", lang)} • $badgeValidity", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                Text("UPI ID: ${config.upiId}", color = TextWhite, fontSize = 12.sp)
                                LocalUriPreview(config.qrCodeUri, Modifier.size(160.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, GoldBorder, RoundedCornerShape(12.dp)))
                                if (planExpiredForRider) {
                                    Button(onClick = { speak("Closing app"); onCloseApp() }, colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = TextWhite), modifier = Modifier.fillMaxWidth()) { Text("CLOSE APP", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                                }
                            }
                        }
                        quotes.forEach { q ->
                            Card(colors = CardDefaults.cardColors(containerColor = BlueSoft), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.shadow(3.dp, RoundedCornerShape(12.dp))) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(q.label, color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                        Surface(color = GreenSave, shape = RoundedCornerShape(6.dp)) { Text("${q.discountPercent}% OFF", color = TextWhite, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) }
                                    }
                                    Text("Base ₹${q.basePrice} → Final ₹${q.finalPrice} • +${q.daysToAdd}d", color = TextWhite, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(onClick = { selectedPlanForProof = "${q.label} (₹${q.finalPrice})"; selectedPlanDays = q.daysToAdd; openUpiPaymentChooser(context, config.upiId, "Captain Smart Pro", q.finalPrice, q.label) }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Pay UPI ₹${q.finalPrice}", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                        Button(onClick = {
                                            selectedPlanForProof = "${q.label} (₹${q.finalPrice})"; selectedPlanDays = q.daysToAdd
                                            val rKey = sanitizePhoneKey(currentRider.phone, deviceId)
                                            db?.child("captain_smart_pro/riders/$rKey/paymentStatus")?.setValue("PENDING")
                                            pushSystemNotification(context, "Payment Proof Requested", "${currentRider.name} selected ${q.label}", 2099, "DIRECT_CHAT", rKey)
                                            activeScreen = "DIRECT_CHAT"
                                        }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.weight(1f)) { Text(tr("send_proof", lang), fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                    }

                    activeScreen == "REFER" -> {
                        val myCode = currentRider.phone.ifBlank { "Set Mobile in Profile" }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = BlueCard),
                            border = BorderStroke(2.dp, GoldBorder),
                            modifier = Modifier.shadow(8.dp, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(BlueSoft, BlueCard, BlueBg))).padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    VehicleSculptedBadge("Bike", "", 48)
                                    Box(
                                        modifier = Modifier.size(66.dp).shadow(8.dp, CircleShape).clip(CircleShape)
                                            .background(Brush.verticalGradient(listOf(GoldAccent, GoldBright))).border(2.dp, TextWhite, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) { Icon(Icons.Default.CardGiftcard, null, tint = BlueBg, modifier = Modifier.size(34.dp)) }
                                    VehicleSculptedBadge("Auto", "", 48)
                                }
                                Text(tr("refer_earn", lang), color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                                Text("Share your Mobile Number ID. New rider and you both get +${config.referBonusDays} Free Days immediately.", color = TextWhite, fontSize = 13.sp, textAlign = TextAlign.Center)
                                Surface(color = BlueBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.shadow(4.dp, RoundedCornerShape(12.dp))) {
                                    Text("ID / Code: $myCode", color = GoldAccent, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    VehicleSculptedBadge("Scooty", "", 38)
                                    VehicleSculptedBadge("EV Scooty", "", 38)
                                    VehicleSculptedBadge("E-Rickshaw", "", 38)
                                    VehicleSculptedBadge("Cab", "", 38)
                                }
                                Button(onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Join Captain Smart Pro with my ID $myCode and get +${config.referBonusDays} free days!") }
                                    context.startActivity(Intent.createChooser(share, "Share Refer Code")); speak("Sharing refer code")
                                }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.fillMaxWidth().height(44.dp)) { Text("SHARE REFER CODE", fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                    }

                    activeScreen == "GROUP_24H" -> {
                        val now = System.currentTimeMillis()
                        val myId = currentRider.phone.ifBlank { "-" }
                        val visibleRiders = if (roleMode == "ADMIN") riders else riders.filter { it.online }
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Captain Smart Pro Group • Your ID: $myId", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    visibleRiders.forEach { r ->
                                        Surface(color = BlueSoft, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, GoldBorder)) {
                                            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                VehicleSculptedBadge(r.vehicle, r.photoUri, 22)
                                                Text(if (roleMode == "ADMIN") "${r.name} (${r.phone})" else r.name, color = TextWhite, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (roleMode == "ADMIN") {
                                        Button(onClick = {
                                            val next = !config.groupCallInviteActive; config = config.copy(groupCallInviteActive = next)
                                            db?.child("captain_smart_pro/config/groupCallInviteActive")?.setValue(next)
                                            if (next) CallForegroundService.start(context, "Group Audio Call", "Admin invited riders") else CallForegroundService.stop(context)
                                        }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text(if (config.groupCallInviteActive) "End Group Call" else "Invite Group Call", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                        OutlinedButton(onClick = {
                                            val next = !config.groupOnlyAdminCanSend; config = config.copy(groupOnlyAdminCanSend = next)
                                            db?.child("captain_smart_pro/config/groupOnlyAdminCanSend")?.setValue(next)
                                        }) { Text(if (config.groupOnlyAdminCanSend) "Only Me: ON" else "Public Chat", color = GoldAccent, fontSize = 11.sp) }
                                    } else if (config.groupCallInviteActive) {
                                        Button(onClick = {
                                            groupCallJoined = !groupCallJoined
                                            if (groupCallJoined) CallForegroundService.start(context, "Group Audio Call", "Joined group call") else CallForegroundService.stop(context)
                                        }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite)) { Text(if (groupCallJoined) "Leave Call" else "Join Group Call", fontSize = 11.sp) }
                                    }
                                }
                            }
                        }
                        chats.filter { it.channel == "GROUP" && !isExpiredHours(it.timestamp, 24, now) }.forEach { m ->
                            Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VehicleSculptedBadge(m.senderVehicle, m.senderPhotoUri, 36)
                                    Column(Modifier.weight(1f)) {
                                        val title = if (m.fromAdmin) "Admin • ${m.mediaType}"
                                        else if (roleMode == "ADMIN") "${m.senderName} (${m.senderPhone}) • ${m.mediaType}"
                                        else "${m.senderName} • ${m.mediaType}"
                                        Text(title, color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        if (m.text.isNotBlank()) Text(m.text, color = TextWhite, fontSize = 13.sp)
                                        if (m.mediaLabel.isNotBlank()) Text("${m.mediaType}: ${m.mediaLabel} (24h)", color = TextLightMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        if (roleMode == "ADMIN" || !config.groupOnlyAdminCanSend) {
                            ChatComposer(
                                context = context, channel = "GROUP", ttlHours = 24,
                                senderName = if (roleMode == "ADMIN") "Admin" else currentRider.name.ifBlank { "Rider" },
                                senderPhone = currentRider.phone, senderVehicle = currentRider.vehicle, senderPhotoUri = currentRider.photoUri,
                                fromAdmin = roleMode == "ADMIN", paymentPlanLabel = "", paymentDays = 0, isApology = false, chatInput = chatInput, onInput = { chatInput = it },
                                mediaType = pendingMediaType, mediaLabel = pendingMediaLabel, mediaUri = pendingMediaUri,
                                onPickMedia = { chatMediaLauncher.launch("*/*") }, isRecording = isRecordingMedia,
                                onToggleRecord = {
                                    if (!isRecordingMedia) {
                                        runCatching {
                                            val f = File(context.cacheDir, "grp_${System.currentTimeMillis()}.m4a")
                                            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                            mr.setAudioSource(MediaRecorder.AudioSource.MIC); mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mr.setOutputFile(f.absolutePath); mr.prepare(); mr.start()
                                            mediaRecorder = mr; tempMediaFile = f; isRecordingMedia = true; pendingMediaType = "AUDIO"; pendingMediaLabel = f.name; speak("Recording started")
                                        }
                                    } else {
                                        runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
                                        mediaRecorder = null; isRecordingMedia = false
                                        tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_GroupAudio")?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name; pendingMediaUri = u.toString() } }
                                        speak("Recording stopped")
                                    }
                                },
                                onSend = { item -> chats = chats + item; db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item); chatInput = ""; pendingMediaType = "TEXT"; pendingMediaLabel = ""; pendingMediaUri = ""; speak("Sent") }
                            )
                        }
                    }

                    activeScreen == "DIRECT_CHAT" -> {
                        val now = System.currentTimeMillis()
                        Text("${tr("live_chat", lang)} • Proof: $selectedPlanForProof", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        chats.filter { it.channel == "DIRECT" && !isExpiredHours(it.timestamp, 12, now) }.forEach { m ->
                            val rKey = sanitizePhoneKey(m.senderPhone, "")
                            val matchedRider = riders.firstOrNull { sanitizePhoneKey(it.phone, it.id) == rKey }
                                ?: RiderAccount(name = m.senderName, phone = m.senderPhone, vehicle = m.senderVehicle)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = if (m.isApology) RedAlert else if (m.fromAdmin) BlueSoft else BlueCard),
                                border = BorderStroke(1.dp, GoldBorder),
                                modifier = Modifier.fillMaxWidth().clickable { if (roleMode == "ADMIN" && adminUnlocked && !m.fromAdmin) selectedRiderForDialog = matchedRider }
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(if (m.fromAdmin) "Admin" else "${m.senderName} (${m.senderPhone}) • ${if (m.isApology) "APOLOGY" else m.paymentStatus}", color = GoldAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    if (m.paymentPlanLabel.isNotBlank()) Text("Tag: ${m.paymentPlanLabel}", color = TextWhite, fontSize = 11.sp)
                                    if (m.text.isNotBlank()) Text(m.text, color = TextWhite, fontSize = 13.sp)
                                    if (m.mediaLabel.isNotBlank()) {
                                        Text("[${m.mediaType}] ${m.mediaLabel}", color = TextLightMuted, fontSize = 11.sp)
                                        if (m.mediaUri.isNotBlank()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TextButton(onClick = {
                                                    runCatching {
                                                        val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                                            setDataAndType(Uri.parse(m.mediaUri), if (m.mediaType == "VIDEO") "video/*" else if (m.mediaType == "AUDIO") "audio/*" else "image/*")
                                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        }
                                                        context.startActivity(openIntent)
                                                    }
                                                }) { Text("View", color = GoldAccent, fontSize = 10.sp) }
                                                TextButton(onClick = {
                                                    val saved = downloadUriToGallery(context, m.mediaUri, m.mediaType)
                                                    Toast.makeText(context, if (saved != null) "Downloaded to gallery" else "Download failed", Toast.LENGTH_SHORT).show()
                                                }) { Text("Download", color = TextWhite, fontSize = 10.sp) }
                                            }
                                        }
                                    }
                                    if (roleMode == "ADMIN" && adminUnlocked && !m.fromAdmin) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (m.isApology) {
                                                Button(onClick = { db?.child("captain_smart_pro/riders/$rKey/blocked")?.setValue(false); speak("Rider unblocked") }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Unblock", fontSize = 10.sp) }
                                            } else {
                                                Button(onClick = { approveRiderPayment(matchedRider, m.paymentDays.coerceAtLeast(30), m.id) }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Approve", fontSize = 10.sp) }
                                                Button(onClick = { rejectFakePayment(matchedRider, m.id) }, colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = TextWhite), modifier = Modifier.weight(1f)) { Text("Fake Cancel", fontSize = 10.sp) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        ChatComposer(
                            context = context, channel = "DIRECT", ttlHours = 12,
                            senderName = if (roleMode == "ADMIN") "Admin" else currentRider.name.ifBlank { "Rider" },
                            senderPhone = currentRider.phone, senderVehicle = currentRider.vehicle, senderPhotoUri = currentRider.photoUri,
                            fromAdmin = roleMode == "ADMIN",
                            paymentPlanLabel = if (roleMode == "RIDER" && !hasActivePlan) selectedPlanForProof else "",
                            paymentDays = selectedPlanDays, isApology = false,
                            chatInput = chatInput, onInput = { chatInput = it }, mediaType = pendingMediaType,
                            mediaLabel = pendingMediaLabel, mediaUri = pendingMediaUri,
                            onPickMedia = { chatMediaLauncher.launch("*/*") }, isRecording = isRecordingMedia,
                            onToggleRecord = {
                                if (!isRecordingMedia) {
                                    runCatching {
                                        val f = File(context.cacheDir, "dir_${System.currentTimeMillis()}.m4a")
                                        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                                        mr.setAudioSource(MediaRecorder.AudioSource.MIC); mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mr.setOutputFile(f.absolutePath); mr.prepare(); mr.start()
                                        mediaRecorder = mr; tempMediaFile = f; isRecordingMedia = true; pendingMediaType = "AUDIO"; pendingMediaLabel = f.name; speak("Recording started")
                                    }
                                } else {
                                    runCatching { mediaRecorder?.stop(); mediaRecorder?.release() }
                                    mediaRecorder = null; isRecordingMedia = false
                                    tempMediaFile?.let { saveMediaToGallery(context, it, "audio/mp4", "CSP_ChatAudio")?.let { u -> pendingMediaLabel = u.lastPathSegment ?: it.name; pendingMediaUri = u.toString() } }
                                    speak("Recording stopped")
                                }
                            },
                            onSend = { item ->
                                chats = chats + item; db?.child("captain_smart_pro/chats/${item.id}")?.setValue(item)
                                if (!item.fromAdmin) pushSystemNotification(context, "Payment/Chat • ${item.senderName}", item.text.ifBlank { "${item.mediaType}: ${item.mediaLabel}" }, 2002, "DIRECT_CHAT", sanitizePhoneKey(item.senderPhone, ""))
                                chatInput = ""; pendingMediaType = "TEXT"; pendingMediaLabel = ""; pendingMediaUri = ""; speak("Sent")
                            }
                        )
                    }

                    activeScreen == "HISTORY" -> {
                        val now = System.currentTimeMillis()
                        val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                        val list = rides.filter { !isExpiredHours(it.timestamp, 12, now) }
                        Text("${tr("history", lang)} (${list.size})", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        list.forEach { r ->
                            Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.5.dp, GoldBorder)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${r.platform} • ₹${r.fare} • ${fmt.format(Date(r.timestamp))}", color = GoldAccent, fontWeight = FontWeight.Bold)
                                    Text("Pickup: ${r.pickupPlace} (${r.pickupKm} km) → Drop: ${r.dropPlace} (${r.dropKm} km)", color = TextWhite, fontSize = 12.sp)
                                    Text("Retries: ${r.retryAttempts} • ${if (r.parcelMode) "Parcel" else "Ride"}", color = TextLightMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    activeScreen == "CALL" -> {
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(if (callState == "RINGING") "Ringing..." else "Live Audio Call", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text(if (callState == "CONNECTED") String.format("%02d:%02d", callSeconds / 60, callSeconds % 60) else "Waiting for Accept", color = TextWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                if (roleMode == "ADMIN" && callRecordingActive) Text("Admin Recording ON", color = GoldAccent, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { speakerOn = !speakerOn; voiceManager.setSpeakerEnabled(speakerOn); speak(if (speakerOn) "Speaker on" else "Speaker off") }) { Text(if (speakerOn) "Speaker ON" else "Speaker OFF", color = TextWhite, fontSize = 11.sp) }
                                    if (roleMode == "ADMIN") OutlinedButton(onClick = { callMuted = !callMuted; voiceManager.setMicMuted(callMuted); speak(if (callMuted) "Muted" else "Unmuted") }) { Text(if (callMuted) "Unmute" else "Mute", color = TextWhite, fontSize = 11.sp) }
                                    Button(onClick = {
                                        stopRingtone(); callState = "IDLE"; db?.child("captain_smart_pro/calls/$activeCallRoomId/state")?.setValue("ENDED")
                                        stopCallRecorderAndSave(); CallForegroundService.stop(context); speak("Call disconnected"); activeScreen = "HOME"
                                    }, colors = ButtonDefaults.buttonColors(containerColor = RedAlert, contentColor = TextWhite)) { Text("Disconnect", fontSize = 11.sp) }
                                }
                                OutlinedButton(onClick = { activeScreen = "HOME" }, border = BorderStroke(1.dp, GoldBorder)) { Text("Use Home Screen During Call", color = GoldAccent, fontSize = 11.sp) }
                            }
                        }
                    }

                    activeScreen == "RIDER_LIST" -> {
                        val q = riderSearchQuery.trim().lowercase(Locale.ROOT)
                        val list = riders.filter { r ->
                            val matchesFilter = when (riderListFilter) {
                                "ONLINE" -> r.online && !r.blocked
                                "OFFLINE" -> !r.online && !r.blocked
                                else -> true
                            }
                            val matchesSearch = q.isBlank() || r.name.lowercase(Locale.ROOT).contains(q) || r.phone.contains(q)
                            matchesFilter && matchesSearch
                        }
                        OutlinedTextField(
                            value = riderSearchQuery, onValueChange = { riderSearchQuery = it },
                            placeholder = { Text("Search rider by name or mobile...", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Text("$riderListFilter Riders (${list.size})", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        list.forEach { r ->
                            val dLeft = ((r.planExpiresAt - System.currentTimeMillis()) / (24L * 3600_000L)).coerceAtLeast(0L)
                            Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.fillMaxWidth().clickable { selectedRiderForDialog = r }) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    VehicleSculptedBadge(r.vehicle, r.photoUri, 44)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("${r.name} • ${r.phone}", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            SmallVehicleChip(r.vehicle)
                                            Text("${if (r.blocked) "BLOCKED" else if (r.online) "Online" else "Offline"} • ${dLeft}d • ₹${r.todayEarnings}", color = TextWhite, fontSize = 10.sp)
                                        }
                                    }
                                    Icon(Icons.Default.MoreVert, null, tint = GoldAccent)
                                }
                            }
                        }
                    }

                    roleMode == "RIDER" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox(tr("today_rides", lang), "${currentRider.todayRides}", "₹${currentRider.todayEarnings}", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                            StatBox(tr("total_rides", lang), "${currentRider.totalAllTimeRides}", "₹${currentRider.totalAllTimeEarnings}", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); speak("Accessibility settings") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text(tr("accessibility", lang), color = TextWhite, fontSize = 9.sp, maxLines = 1) }
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); speak("Battery settings") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text(tr("battery", lang), color = TextWhite, fontSize = 9.sp, maxLines = 1) }
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))); speak("Overlay settings") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text(tr("overlay", lang), color = TextWhite, fontSize = 9.sp, maxLines = 1) }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.5.dp, GoldBorder), modifier = Modifier.shadow(3.dp, RoundedCornerShape(12.dp))) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("⚡ Rapido • $batteryPct% • $networkStatus", color = GoldAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    Text(if (autoAcceptOn) "● Auto-Accept + Retry ON" else "❚❚ Standby", color = TextWhite, fontSize = 11.sp)
                                }
                                Button(
                                    onClick = {
                                        if (!hasActivePlan) { activeScreen = "PLANS"; speak("Recharge required") }
                                        else { autoAcceptOn = !autoAcceptOn; syncAutoAcceptPrefs(); speak(if (autoAcceptOn) "Auto accept on" else "Auto accept off") }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (autoAcceptOn) GreenSave else GoldBright, contentColor = if (autoAcceptOn) TextWhite else BlueBg),
                                    border = BorderStroke(1.5.dp, GoldBorder), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) { Text(if (autoAcceptOn) "AUTO ON" else "AUTO OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { syncLiveLocationOnce(); speak("Live location shared"); Toast.makeText(context, "GPS synced", Toast.LENGTH_SHORT).show() }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text("📍 GPS LIVE", color = TextWhite, fontSize = 10.sp) }
                            OutlinedButton(onClick = { parcelModeOn = !parcelModeOn; syncAutoAcceptPrefs(); speak(if (parcelModeOn) "Parcel mode on" else "Parcel mode off") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text(if (parcelModeOn) "📦 PARCEL ON" else "📦 PARCEL OFF", color = GoldAccent, fontSize = 10.sp) }
                            OutlinedButton(onClick = { openRideMode = !openRideMode; speak(if (openRideMode) "Open ride mode on" else "Open ride mode off") }, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(2.dp)) { Text(if (openRideMode) "OPEN ON" else "OPEN OFF", color = GoldAccent, fontSize = 10.sp) }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                RuleRow("Pickup Max (Km)", pickupKmInput, { pickupKmInput = it }, pickupFilterOn) { pickupFilterOn = it; speak(if (it) "Pickup filter on" else "Pickup filter off") }
                                RuleRow("Drop Max (Km)", dropKmInput, { dropKmInput = it }, dropFilterOn) { dropFilterOn = it; speak(if (it) "Drop filter on" else "Drop filter off") }
                                RuleRow("Min Fare + Tip (₹)", minFareInput, { minFareInput = it }, minFareFilterOn) { minFareFilterOn = it; speak(if (it) "Min fare on" else "Min fare off") }
                                ToggleRow("Only Rapido", onlyRapidoOn) { onlyRapidoOn = it; speak(if (it) "Only Rapido on" else "Only Rapido off") }
                                ToggleRow("Play Sound / TTS", config.playSoundTts) { config = config.copy(playSoundTts = it); speak(if (it) "Sound on" else "Sound off") }
                                Button(onClick = { syncAutoAcceptPrefs(); speak("Preferences saved"); Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show() }, colors = ButtonDefaults.buttonColors(containerColor = GreenSave, contentColor = TextWhite), modifier = Modifier.fillMaxWidth().height(38.dp)) { Text(tr("save_prefs", lang), fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                            }
                        }
                        SocialRow(config) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))); speak("Opening link") } }
                    }

                    else -> {
                        val onlineCount = riders.count { it.online && !it.blocked }
                        val offlineCount = (riders.size - onlineCount).coerceAtLeast(0)
                        val totalEarning = riders.sumOf { it.totalAllTimeEarnings }
                        val totalRides = riders.sumOf { it.totalAllTimeRides }
                        val todayEarningSum = riders.sumOf { it.todayEarnings }
                        val todayRidesSum = riders.sumOf { it.todayRides }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox("Total Riders", "${riders.size}", "Search", Modifier.weight(1f)) { riderListFilter = "ALL"; activeScreen = "RIDER_LIST" }
                            StatBox("Online", "$onlineCount", "Active", Modifier.weight(1f)) { riderListFilter = "ONLINE"; activeScreen = "RIDER_LIST" }
                            StatBox("Offline", "$offlineCount", "Away", Modifier.weight(1f)) { riderListFilter = "OFFLINE"; activeScreen = "RIDER_LIST" }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            StatBox("Today", "$todayRidesSum", "₹$todayEarningSum", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                            StatBox("All-Time", "$totalRides", "₹$totalEarning", Modifier.weight(1f)) { activeScreen = "HISTORY" }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Publish Notice (Stays Until Removed)", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                OutlinedTextField(value = noticeInput, onValueChange = { noticeInput = it }, placeholder = { Text("Type notice here...", color = TextLightMuted) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = {
                                        if (noticeInput.isNotBlank()) { val clean = noticeInput.trim(); config = config.copy(pinnedNotice = clean); configDirtyUntil = System.currentTimeMillis() + 6000L; db?.child("captain_smart_pro/config/pinnedNotice")?.setValue(clean); noticeInput = ""; speak("Notice published") }
                                    }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg), modifier = Modifier.weight(1f)) { Text("PUBLISH", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    Button(onClick = { showAdminPlanDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = BlueSoft, contentColor = GoldAccent), border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) { Text("UPI & QR", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    Button(onClick = { showAdminSocialDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = BlueSoft, contentColor = GoldAccent), border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) { Text("LINKS", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        SocialRow(config) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    context: Context, channel: String, ttlHours: Int, senderName: String, senderPhone: String,
    senderVehicle: String, senderPhotoUri: String, fromAdmin: Boolean, paymentPlanLabel: String,
    paymentDays: Int, isApology: Boolean, chatInput: String, onInput: (String) -> Unit, mediaType: String,
    mediaLabel: String, mediaUri: String, onPickMedia: () -> Unit, isRecording: Boolean,
    onToggleRecord: () -> Unit, onSend: (ChatItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPickMedia, border = BorderStroke(1.dp, GoldBorder), modifier = Modifier.weight(1f)) { Text("Photo / Video", color = GoldAccent, fontSize = 11.sp) }
            OutlinedButton(onClick = onToggleRecord, border = BorderStroke(1.dp, if (isRecording) RedAlert else GoldBorder), modifier = Modifier.weight(1f)) { Text(if (isRecording) "Stop Rec" else "Audio Rec", color = if (isRecording) RedAlert else GoldAccent, fontSize = 11.sp) }
        }
        if (mediaLabel.isNotBlank()) Text("Ready ($mediaType): $mediaLabel", color = GoldAccent, fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = chatInput, onValueChange = onInput, placeholder = { Text(if (isApology) "Apology..." else "Write message...", color = TextLightMuted) }, modifier = Modifier.weight(1f))
            Button(onClick = {
                if (chatInput.isNotBlank() || mediaLabel.isNotBlank()) {
                    val now = System.currentTimeMillis()
                    onSend(
                        ChatItem(
                            id = "c_$now", channel = channel, senderName = senderName, senderPhone = senderPhone,
                            senderVehicle = senderVehicle, senderPhotoUri = senderPhotoUri, text = chatInput.trim(),
                            mediaType = if (mediaLabel.isNotBlank()) mediaType else "TEXT", mediaLabel = mediaLabel, mediaUri = mediaUri,
                            paymentPlanLabel = paymentPlanLabel, paymentDays = paymentDays, isApology = isApology,
                            paymentStatus = if (!fromAdmin && paymentPlanLabel.isNotBlank()) "PENDING" else "NONE",
                            fromAdmin = fromAdmin, downloadable = true, timestamp = now, expiresAt = now + ttlHours * 3600_000L
                        )
                    )
                    Toast.makeText(context, "Sent (${ttlHours}h auto-delete)", Toast.LENGTH_SHORT).show()
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = GoldBright, contentColor = BlueBg)) { Text("Send", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun RuleRow(label: String, value: String, onValue: (String) -> Unit, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(BlueSoft, RoundedCornerShape(8.dp)).border(1.dp, GoldBorder, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = TextWhite, fontSize = 11.sp, modifier = Modifier.weight(1f))
        OutlinedTextField(value = value, onValueChange = onValue, singleLine = true, modifier = Modifier.width(68.dp).height(46.dp))
        Switch(checked = checked, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedThumbColor = TextWhite, checkedTrackColor = GreenSave))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(BlueSoft, RoundedCornerShape(8.dp)).border(1.dp, GoldBorder, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextWhite, fontSize = 11.sp)
        Switch(checked = checked, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedThumbColor = TextWhite, checkedTrackColor = GreenSave))
    }
}

@Composable
private fun StatBox(title: String, value: String, sub: String, modifier: Modifier, onClick: () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = BlueCard), border = BorderStroke(1.dp, GoldBorder), modifier = modifier.shadow(2.dp, RoundedCornerShape(10.dp)).clickable { onClick() }) {
        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = TextWhite, fontSize = 10.sp, maxLines = 1)
            Text(value, color = GoldAccent, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(sub, color = TextLightMuted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun SocialRow(config: AppConfig, onOpen: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(
            "FB" to config.facebookUrl, "WA" to config.whatsappUrl, "TG" to config.telegramUrl,
            "YT" to config.youtubeUrl, "IG" to config.instagramUrl, "X" to config.twitterUrl
        ).forEach { (label, url) ->
            OutlinedButton(onClick = { onOpen(url) }, border = BorderStroke(1.dp, GoldBorder), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp), modifier = Modifier.weight(1f).height(32.dp)) {
                Text(label, color = GoldAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
