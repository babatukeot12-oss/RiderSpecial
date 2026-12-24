package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ==================== Data Models ====================

data class RiderAccount(
    val id: String,
    val name: String,
    val mobile: String,
    val vehicle: String, // Bike, Scooty, EV Scooty, Auto, Cab
    val validityDays: Int,
    val isOnline: Boolean,
    val todayRides: Int = 0,
    val totalRides: Int = 0,
    val todayEarning: Int = 0,
    val totalEarning: Int = 0,
    val referrals: Int = 0,
    val isBlocked: Boolean = false
)

data class ChatMessage(
    val id: String,
    val senderName: String,
    val senderMobile: String,
    val text: String,
    val mediaType: String = "TEXT", // TEXT, PHOTO, VIDEO, AUDIO
    val timestampMillis: Long,
    val autoDeleteHours: Int = 12 // Personal: 12h, Group: 24h
)

data class AppPlanSettings(
    val upiId: String = "captain.smart@upi",
    val plan1MonthPrice: Int = 49,
    val plan2MonthPrice: Int = 89,
    val plan3MonthPrice: Int = 129,
    val discountPercent: Int = 0,
    val newRiderBonusDays: Int = 5,
    val oldRiderBonusDays: Int = 5,
    val freeTrialDays: Int = 2,
    val fbLink: String = "https://facebook.com",
    val ytLink: String = "https://youtube.com",
    val waLink: String = "https://whatsapp.com",
    val tgLink: String = "https://telegram.org"
)

enum class AppScreen {
    RIDER_HOME,
    ADMIN_HOME,
    ADMIN_ALL_RIDERS,
    LIVE_CHAT,
    GROUP_CHAT,
    REFER_AND_EARN,
    SUBSCRIPTION_EXPIRED,
    ADMIN_NOTIFICATIONS,
    ADMIN_PLANS_QR,
    ADMIN_SOCIAL_LINKS,
    ADMIN_REFER_SETTINGS
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CaptainSmartProApp()
        }
    }
}

@Composable
fun CaptainSmartProApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("CaptainSmartPrefs", Context.MODE_PRIVATE) }

    var currentScreen by remember { mutableStateOf(AppScreen.RIDER_HOME) }
    var isAdminLoggedIn by remember { mutableStateOf(false) }

    // Security Verification (Admin password + New Device Wife Name question)
    var showSecurityDialog by remember { mutableStateOf(false) }
    var securityAnswer by remember { mutableStateOf("") }
    var adminPassInput by remember { mutableStateOf("") }
    var securityQuestionRequired by remember { mutableStateOf(true) }

    var settings by remember {
        mutableStateOf(
            AppPlanSettings(
                upiId = prefs.getString("upi_id", "captain.smart@upi") ?: "captain.smart@upi",
                plan1MonthPrice = prefs.getInt("p1", 49),
                plan2MonthPrice = prefs.getInt("p2", 89),
                plan3MonthPrice = prefs.getInt("p3", 129),
                discountPercent = prefs.getInt("discount", 0),
                newRiderBonusDays = prefs.getInt("new_bonus", 5),
                oldRiderBonusDays = prefs.getInt("old_bonus", 5),
                freeTrialDays = prefs.getInt("free_trial", 2),
                fbLink = prefs.getString("fb", "https://facebook.com") ?: "https://facebook.com",
                ytLink = prefs.getString("yt", "https://youtube.com") ?: "https://youtube.com",
                waLink = prefs.getString("wa", "https://whatsapp.com") ?: "https://whatsapp.com",
                tgLink = prefs.getString("tg", "https://telegram.org") ?: "https://telegram.org"
            )
        )
    }

    val riders = remember {
        mutableStateListOf(
            RiderAccount("1", "Rahul Roy", "9954012345", "Bike", 1, true, 2, 45, 210, 4200, 1),
            RiderAccount("2", "Amit Das", "9387690483", "Bike", 99, true, 5, 120, 580, 12500, 3),
            RiderAccount("3", "Dipak Bora", "6294914051", "Auto", 25, false, 0, 80, 0, 9100, 0),
            RiderAccount("4", "Dina Keot", "9954681428", "Bike", 32, true, 4, 255, 450, 28500, 5)
        )
    }

    var currentRider by remember { mutableStateOf(riders.first()) }
    var selectedRiderForAdmin by remember { mutableStateOf<RiderAccount?>(null) }

    // Live Call State (Shown at TOP)
    var isIncomingCallActive by remember { mutableStateOf(false) }
    var activeCallTitle by remember { mutableStateOf("") }

    val now = System.currentTimeMillis()
    val liveChatMessages = remember {
        mutableStateListOf(
            ChatMessage("m1", "Rahul Roy", "9954012345", "[PHOTO] Payment Screenshot", "PHOTO", now, 12),
            ChatMessage("m2", "Admin", "ADMIN", "Approved your plan", "TEXT", now, 12)
        )
    }
    val groupMessages = remember {
        mutableStateListOf(
            ChatMessage("g1", "Admin", "ADMIN", "Welcome to Captain Smart Pro Group!", "TEXT", now, 24),
            ChatMessage("g2", "Babatu Keot", "9954681428", "Sabhi riders ko namaskar", "TEXT", now, 24)
        )
    }

    // Auto-delete filter (12h Personal, 24h Group)
    LaunchedEffect(Unit) {
        val current = System.currentTimeMillis()
        liveChatMessages.removeAll { (current - it.timestampMillis) > it.autoDeleteHours * 3600 * 1000L }
        groupMessages.removeAll { (current - it.timestampMillis) > it.autoDeleteHours * 3600 * 1000L }
    }

    val bgDark = Color(0xFF0B1426)
    val cardBg = Color(0xFF13203B)
    val goldColor = Color(0xFFFFC107)

    Box(modifier = Modifier.fillMaxSize().background(bgDark)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // 1. Live Call Banner (Always at TOP)
            if (isIncomingCallActive) {
                Surface(color = Color(0xFF1B5E20), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(activeCallTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Online Audio Call • Ringing...", color = Color(0xFFC8E6C9), fontSize = 12.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { Toast.makeText(context, "Call Connected", Toast.LENGTH_SHORT).show() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text("Receive", color = Color.White, fontSize = 12.sp) }
                            Button(
                                onClick = { isIncomingCallActive = false },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text("End", color = Color.White, fontSize = 12.sp) }
                        }
                    }
                }
            }

            // 2. Top Header (Rider photo, name, mobile, vehicle icon + Three-dot menu)
            TopAppBarHeader(
                isAdmin = isAdminLoggedIn,
                rider = currentRider,
                goldColor = goldColor,
                onAdminClick = {
                    if (isAdminLoggedIn) {
                        isAdminLoggedIn = false
                        currentScreen = AppScreen.RIDER_HOME
                    } else {
                        showSecurityDialog = true
                    }
                },
                onProfileClick = {
                    if (isAdminLoggedIn) selectedRiderForAdmin = currentRider
                },
                onMenuSelect = { action ->
                    when (action) {
                        "NOTIFICATIONS" -> currentScreen = AppScreen.ADMIN_NOTIFICATIONS
                        "PLANS_QR" -> currentScreen = AppScreen.ADMIN_PLANS_QR
                        "SOCIAL_LINKS" -> currentScreen = AppScreen.ADMIN_SOCIAL_LINKS
                        "REFER_SETTINGS" -> currentScreen = AppScreen.ADMIN_REFER_SETTINGS
                        "ALL_RIDERS" -> currentScreen = AppScreen.ADMIN_ALL_RIDERS
                        "GROUP_CHAT" -> currentScreen = AppScreen.GROUP_CHAT
                        "LIVE_CHAT" -> currentScreen = AppScreen.LIVE_CHAT
                        "REFER_PAGE" -> currentScreen = AppScreen.REFER_AND_EARN
                        "RIDER_PANEL" -> {
                            isAdminLoggedIn = false
                            currentScreen = AppScreen.RIDER_HOME
                        }
                        "ADMIN_HOME" -> {
                            isAdminLoggedIn = true
                            currentScreen = AppScreen.ADMIN_HOME
                        }
                    }
                }
            )

            // 3. Main Screen Switcher
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (currentScreen) {
                    AppScreen.RIDER_HOME -> RiderHomeScreen(
                        rider = currentRider,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onRechargeClick = { currentScreen = AppScreen.SUBSCRIPTION_EXPIRED },
                        onReferClick = { currentScreen = AppScreen.REFER_AND_EARN },
                        onLiveChatClick = { currentScreen = AppScreen.LIVE_CHAT },
                        onGroupChatClick = { currentScreen = AppScreen.GROUP_CHAT }
                    )

                    AppScreen.ADMIN_HOME -> AdminHomeScreen(
                        riders = riders,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onAllRidersClick = { currentScreen = AppScreen.ADMIN_ALL_RIDERS },
                        onLinksClick = { currentScreen = AppScreen.ADMIN_SOCIAL_LINKS },
                        onUpiQrClick = { currentScreen = AppScreen.ADMIN_PLANS_QR }
                    )

                    AppScreen.ADMIN_ALL_RIDERS -> AdminAllRidersScreen(
                        riders = riders,
                        cardBg = cardBg,
                        onBack = { currentScreen = AppScreen.ADMIN_HOME },
                        onSelectRider = { selectedRiderForAdmin = it }
                    )

                    AppScreen.LIVE_CHAT -> ChatScreenWithTopInput(
                        title = "Live Chat • Proof & Support",
                        subtitle = "12h auto-delete • Media Downloadable",
                        messages = liveChatMessages,
                        isAdmin = isAdminLoggedIn,
                        hideMobileNumber = false,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onBack = { currentScreen = if (isAdminLoggedIn) AppScreen.ADMIN_HOME else AppScreen.RIDER_HOME },
                        onCallClick = {
                            activeCallTitle = "Live Call: ${if (isAdminLoggedIn) currentRider.name else "Admin"}"
                            isIncomingCallActive = true
                        },
                        onSendMessage = { msg, type ->
                            liveChatMessages.add(
                                0,
                                ChatMessage(
                                    id = System.currentTimeMillis().toString(),
                                    senderName = if (isAdminLoggedIn) "Admin" else currentRider.name,
                                    senderMobile = if (isAdminLoggedIn) "ADMIN" else currentRider.mobile,
                                    text = msg,
                                    mediaType = type,
                                    timestampMillis = System.currentTimeMillis(),
                                    autoDeleteHours = 12
                                )
                            )
                        }
                    )

                    AppScreen.GROUP_CHAT -> ChatScreenWithTopInput(
                        title = "Captain Smart Pro Group",
                        subtitle = "24h auto-delete • Numbers Hidden for Riders",
                        messages = groupMessages,
                        isAdmin = isAdminLoggedIn,
                        hideMobileNumber = !isAdminLoggedIn,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onBack = { currentScreen = if (isAdminLoggedIn) AppScreen.ADMIN_HOME else AppScreen.RIDER_HOME },
                        onCallClick = {
                            activeCallTitle = "Group Audio Call: Admin"
                            isIncomingCallActive = true
                        },
                        onSendMessage = { msg, type ->
                            groupMessages.add(
                                0,
                                ChatMessage(
                                    id = System.currentTimeMillis().toString(),
                                    senderName = if (isAdminLoggedIn) "Admin" else currentRider.name,
                                    senderMobile = if (isAdminLoggedIn) "ADMIN" else currentRider.mobile,
                                    text = msg,
                                    mediaType = type,
                                    timestampMillis = System.currentTimeMillis(),
                                    autoDeleteHours = 24
                                )
                            )
                        }
                    )

                    AppScreen.REFER_AND_EARN -> ReferAndEarn3DScreen(
                        rider = currentRider,
                        settings = settings,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onBack = { currentScreen = AppScreen.RIDER_HOME }
                    )

                    AppScreen.SUBSCRIPTION_EXPIRED -> SubscriptionPlanScreen(
                        isPlanActuallyExpired = currentRider.validityDays <= 0,
                        settings = settings,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onLiveChatClick = { currentScreen = AppScreen.LIVE_CHAT },
                        onBack = { currentScreen = AppScreen.RIDER_HOME }
                    )

                    AppScreen.ADMIN_NOTIFICATIONS -> AdminNotificationsScreen(
                        messages = liveChatMessages,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onBack = { currentScreen = AppScreen.ADMIN_HOME }
                    )

                    AppScreen.ADMIN_PLANS_QR -> AdminPlansQrScreen(
                        settings = settings,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onSave = { updated ->
                            settings = updated
                            prefs.edit()
                                .putString("upi_id", updated.upiId)
                                .putInt("p1", updated.plan1MonthPrice)
                                .putInt("p2", updated.plan2MonthPrice)
                                .putInt("p3", updated.plan3MonthPrice)
                                .putInt("discount", updated.discountPercent)
                                .apply()
                            Toast.makeText(context, "Plans & UPI Saved Successfully!", Toast.LENGTH_SHORT).show()
                        },
                        onBack = { currentScreen = AppScreen.ADMIN_HOME }
                    )

                    AppScreen.ADMIN_SOCIAL_LINKS -> AdminSocialLinksScreen(
                        settings = settings,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onSave = { updated ->
                            settings = updated
                            prefs.edit()
                                .putString("fb", updated.fbLink)
                                .putString("yt", updated.ytLink)
                                .putString("wa", updated.waLink)
                                .putString("tg", updated.tgLink)
                                .apply()
                            Toast.makeText(context, "Social Links Updated!", Toast.LENGTH_SHORT).show()
                        },
                        onBack = { currentScreen = AppScreen.ADMIN_HOME }
                    )

                    AppScreen.ADMIN_REFER_SETTINGS -> AdminReferSettingsScreen(
                        settings = settings,
                        cardBg = cardBg,
                        goldColor = goldColor,
                        onSave = { updated ->
                            settings = updated
                            prefs.edit()
                                .putInt("new_bonus", updated.newRiderBonusDays)
                                .putInt("old_bonus", updated.oldRiderBonusDays)
                                .putInt("free_trial", updated.freeTrialDays)
                                .apply()
                            Toast.makeText(context, "Referral Bonus Updated!", Toast.LENGTH_SHORT).show()
                        },
                        onBack = { currentScreen = AppScreen.ADMIN_HOME }
                    )
                }
            }
        }

        // Admin Login & Security Question Dialog
        if (showSecurityDialog) {
            AlertDialog(
                onDismissRequest = { showSecurityDialog = false },
                containerColor = cardBg,
                title = { Text("Admin Verification", color = goldColor, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = adminPassInput,
                            onValueChange = { adminPassInput = it },
                            label = { Text("Admin Password", color = Color.LightGray) },
                            singleLine = true
                        )
                        if (securityQuestionRequired) {
                            OutlinedTextField(
                                value = securityAnswer,
                                onValueChange = { securityAnswer = it },
                                label = { Text("What is your wife name?", color = goldColor) },
                                singleLine = true
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (adminPassInput == "dinakeot1990" &&
                                (!securityQuestionRequired || securityAnswer.equals("Bobita Gowala Keot", ignoreCase = true))
                            ) {
                                isAdminLoggedIn = true
                                currentScreen = AppScreen.ADMIN_HOME
                                showSecurityDialog = false
                                adminPassInput = ""
                                securityAnswer = ""
                            } else {
                                Toast.makeText(context, "Wrong password or security answer!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = goldColor)
                    ) { Text("Login", color = Color.Black, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showSecurityDialog = false }) { Text("Cancel", color = Color.White) }
                }
            )
        }

        // Admin Rider Management / Delete ID Dialog
        selectedRiderForAdmin?.let { rider ->
            AlertDialog(
                onDismissRequest = { selectedRiderForAdmin = null },
                containerColor = cardBg,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(goldColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(rider.name.take(1), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                        Column {
                            Text(rider.name, color = Color.White, fontWeight = FontWeight.Bold)
                            Text("ID: ${rider.mobile} • ${rider.vehicle} • ${rider.validityDays}d", color = Color.LightGray, fontSize = 12.sp)
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Rides: ${rider.totalRides} • Referrals: ${rider.referrals}", color = Color(0xFF4CAF50), fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    activeCallTitle = "Call to ${rider.name}"
                                    isIncomingCallActive = true
                                    selectedRiderForAdmin = null
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                            ) { Text("Online Call", fontSize = 12.sp) }
                            Button(
                                onClick = {
                                    riders.removeAll { it.id == rider.id }
                                    selectedRiderForAdmin = null
                                    Toast.makeText(context, "Account Deleted! Re-signup will grant new free trial.", Toast.LENGTH_LONG).show()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB71C1C))
                            ) { Text("Delete ID", fontSize = 12.sp) }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selectedRiderForAdmin = null }) { Text("Close", color = goldColor) }
                }
            )
        }
    }
}

@Composable
fun TopAppBarHeader(
    isAdmin: Boolean,
    rider: RiderAccount,
    goldColor: Color,
    onAdminClick: () -> Unit,
    onProfileClick: () -> Unit,
    onMenuSelect: (String) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF0E1A33)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onAdminClick,
                colors = ButtonDefaults.buttonColors(containerColor = goldColor),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(if (isAdmin) "ADMIN" else "RIDER", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.clickable { onProfileClick() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF283593)).border(1.5.dp, goldColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(rider.name.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Captain Smart Pro", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("${rider.name} • ${rider.mobile} • 🛵 ${rider.vehicle} • ${rider.validityDays}d", color = Color(0xFFB0BEC5), fontSize = 11.sp)
                }
            }
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                if (isAdmin) {
                    DropdownMenuItem(text = { Text("Notifications (24h)") }, onClick = { menuExpanded = false; onMenuSelect("NOTIFICATIONS") })
                    DropdownMenuItem(text = { Text("Plans, Discounts, UPI & QR") }, onClick = { menuExpanded = false; onMenuSelect("PLANS_QR") })
                    DropdownMenuItem(text = { Text("Social Media Links") }, onClick = { menuExpanded = false; onMenuSelect("SOCIAL_LINKS") })
                    DropdownMenuItem(text = { Text("Refer & Earn Settings") }, onClick = { menuExpanded = false; onMenuSelect("REFER_SETTINGS") })
                    DropdownMenuItem(text = { Text("All Riders") }, onClick = { menuExpanded = false; onMenuSelect("ALL_RIDERS") })
                    DropdownMenuItem(text = { Text("Captain Smart Group") }, onClick = { menuExpanded = false; onMenuSelect("GROUP_CHAT") })
                    DropdownMenuItem(text = { Text("Live Chat") }, onClick = { menuExpanded = false; onMenuSelect("LIVE_CHAT") })
                    DropdownMenuItem(text = { Text("Switch to Rider Panel") }, onClick = { menuExpanded = false; onMenuSelect("RIDER_PANEL") })
                } else {
                    DropdownMenuItem(text = { Text("Live Chat") }, onClick = { menuExpanded = false; onMenuSelect("LIVE_CHAT") })
                    DropdownMenuItem(text = { Text("Captain Smart Group") }, onClick = { menuExpanded = false; onMenuSelect("GROUP_CHAT") })
                    DropdownMenuItem(text = { Text("Refer & Earn") }, onClick = { menuExpanded = false; onMenuSelect("REFER_PAGE") })
                }
            }
        }
    }
}

@Composable
fun RiderHomeScreen(
    rider: RiderAccount,
    cardBg: Color,
    goldColor: Color,
    onRechargeClick: () -> Unit,
    onReferClick: () -> Unit,
    onLiveChatClick: () -> Unit,
    onGroupChatClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBg).border(1.dp, goldColor, RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (rider.validityDays > 0) "Active: ${rider.validityDays}d remaining" else "Plan Expired!",
                color = if (rider.validityDays > 0) Color(0xFF4CAF50) else Color(0xFFFF5252),
                fontWeight = FontWeight.Bold
            )
            Button(onClick = onRechargeClick, colors = ButtonDefaults.buttonColors(containerColor = goldColor)) {
                Text("RECHARGE", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Today Rides", "${rider.todayRides}", cardBg, Modifier.weight(1f))
            StatCard("Total Rides", "${rider.totalRides}", cardBg, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("💰 Today Earning", "₹${rider.todayEarning}", cardBg, Modifier.weight(1f))
            StatCard("🏆 Total Earning", "₹${rider.totalEarning}", cardBg, Modifier.weight(1f))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onLiveChatClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E88E5))) { Text("Live Chat", fontSize = 12.sp) }
            Button(onClick = onGroupChatClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))) { Text("Group Chat", fontSize = 12.sp) }
            Button(onClick = onReferClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = goldColor)) { Text("Refer 3D", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun StatCard(label: String, value: String, bg: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, Color(0xFF2B3E63), RoundedCornerShape(12.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color(0xFFB0BEC5), fontSize = 12.sp)
        Spacer(modifier = Modifier.height(4.dp))
        Text(value, color = Color(0xFFFFC107), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

@Composable
fun ChatScreenWithTopInput(
    title: String,
    subtitle: String,
    messages: List<ChatMessage>,
    isAdmin: Boolean,
    hideMobileNumber: Boolean,
    cardBg: Color,
    goldColor: Color,
    onBack: () -> Unit,
    onCallClick: () -> Unit,
    onSendMessage: (String, String) -> Unit
) {
    var messageText by remember { mutableStateOf("") }
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, color = goldColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(subtitle, color = Color.LightGray, fontSize = 11.sp)
            }
            Button(onClick = onCallClick, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))) { Text("Call", color = Color.White) }
        }

        // Message input box at TOP
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = messageText,
                onValueChange = { messageText = it },
                placeholder = { Text("Type message...", color = Color.Gray) },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Button(
                onClick = {
                    if (messageText.isNotBlank()) {
                        onSendMessage(messageText, "TEXT")
                        messageText = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = goldColor)
            ) { Text("Send", color = Color.Black, fontWeight = FontWeight.Bold) }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onSendMessage("[PHOTO/VIDEO] Attached Media", "PHOTO") }, modifier = Modifier.weight(1f)) { Text("Photo / Video / File", color = Color.White, fontSize = 12.sp) }
            OutlinedButton(onClick = { onSendMessage("[AUDIO] Voice Recording.m4a", "AUDIO") }, modifier = Modifier.weight(1f)) { Text("Audio Rec", color = Color.White, fontSize = 12.sp) }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { msg ->
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cardBg).border(1.dp, Color(0xFF2B3E63), RoundedCornerShape(10.dp)).padding(10.dp)) {
                    val header = if (hideMobileNumber) msg.senderName else "${msg.senderName} (${msg.senderMobile})"
                    Text(header, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(msg.text, color = Color(0xFFE0E0E0), fontSize = 13.sp)
                    if (msg.mediaType != "TEXT") {
                        Text(
                            "Download to Gallery",
                            color = goldColor,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp).clickable {
                                Toast.makeText(context, "Downloading ${msg.mediaType}...", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReferAndEarn3DScreen(
    rider: RiderAccount,
    settings: AppPlanSettings,
    cardBg: Color,
    goldColor: Color,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth()) { OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) } }
        Text("REFER & EARN PROGRAM", color = goldColor, fontWeight = FontWeight.Bold, fontSize = 20.sp)

        val vehicles = listOf("🏍️ Bike", "🛵 Scooty", "⚡🛵 EV Scooty", "🛺 Auto", "🚕 Cab / Taxi")
        vehicles.forEach { v ->
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF1A237E), Color(0xFF0D47A1))))
                    .border(2.dp, goldColor, RoundedCornerShape(16.dp)).padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(v, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Old Rider Bonus", "+${settings.oldRiderBonusDays}d", cardBg, Modifier.weight(1f))
            StatCard("New Rider Bonus", "+${settings.newRiderBonusDays}d", cardBg, Modifier.weight(1f))
        }
        Text("Your Code: ${rider.mobile}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun SubscriptionPlanScreen(
    isPlanActuallyExpired: Boolean,
    settings: AppPlanSettings,
    cardBg: Color,
    goldColor: Color,
    onLiveChatClick: () -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
            Button(onClick = onLiveChatClick, colors = ButtonDefaults.buttonColors(containerColor = goldColor)) { Text("LIVE CHAT", color = Color.Black, fontWeight = FontWeight.Bold) }
        }
        Text("UPI ID: ${settings.upiId}", color = goldColor, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("1 Month: ₹${settings.plan1MonthPrice} | 2 Month: ₹${settings.plan2MonthPrice} | 3 Month: ₹${settings.plan3MonthPrice} (${settings.discountPercent}% OFF)", color = Color.White)

        if (isPlanActuallyExpired) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF9B111E), Color(0xFF5D0000))))
                    .border(2.5.dp, goldColor, RoundedCornerShape(16.dp)).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("📢 ⚠️ महत्वपूर्ण सूचना ⚠️", color = goldColor, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "अपना पसंदीदा Subscription Plan चुनकर Recharge ज़रूर करें। बिना Active Plan के आप Captain Smart Pro की सुविधाओं का पूरा लाभ नहीं उठा पाएंगे। देर न करें, आज ही अपना Plan Activate करें!",
                    color = Color.White, textAlign = TextAlign.Center, fontSize = 14.sp
                )
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(goldColor).padding(8.dp), contentAlignment = Alignment.Center) {
                    Text("★ Captain Smart Pro - Riders की सुविधा के लिए ★", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun AdminHomeScreen(
    riders: List<RiderAccount>,
    cardBg: Color,
    goldColor: Color,
    onAllRidersClick: () -> Unit,
    onLinksClick: () -> Unit,
    onUpiQrClick: () -> Unit
) {
    val onlineCount = riders.count { it.isOnline }
    val offlineCount = riders.count { !it.isOnline }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Total Riders", "${riders.size}", cardBg, Modifier.weight(1f))
            StatCard("Online", "$onlineCount", cardBg, Modifier.weight(1f))
            StatCard("Offline", "$offlineCount", cardBg, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAllRidersClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A1B9A))) { Text("All Riders", color = Color.White) }
            Button(onClick = onUpiQrClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = goldColor)) { Text("UPI & QR", color = Color.Black, fontWeight = FontWeight.Bold) }
            Button(onClick = onLinksClick, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1565C0))) { Text("LINKS", color = Color.White) }
        }
    }
}

@Composable
fun AdminAllRidersScreen(
    riders: List<RiderAccount>,
    cardBg: Color,
    onBack: () -> Unit,
    onSelectRider: (RiderAccount) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val filtered = when (filter) {
        "ONLINE" -> riders.filter { it.isOnline }
        "OFFLINE" -> riders.filter { !it.isOnline }
        else -> riders
    }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { filter = "ALL" }, modifier = Modifier.weight(1f)) { Text("ALL (${riders.size})") }
            Button(onClick = { filter = "ONLINE" }, modifier = Modifier.weight(1f)) { Text("ONLINE (${riders.count { it.isOnline }})") }
            Button(onClick = { filter = "OFFLINE" }, modifier = Modifier.weight(1f)) { Text("OFFLINE (${riders.count { !it.isOnline }})") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { r ->
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cardBg).clickable { onSelectRider(r) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("${r.name} • ${r.mobile}", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${r.vehicle} • ${r.validityDays}d • Ref: ${r.referrals}", color = Color.LightGray, fontSize = 12.sp)
                    }
                    Text(if (r.isOnline) "ONLINE" else "OFFLINE", color = if (r.isOnline) Color(0xFF4CAF50) else Color.Gray, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun AdminNotificationsScreen(messages: List<ChatMessage>, cardBg: Color, goldColor: Color, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Text("Notifications (24h Auto-Delete)", color = goldColor, fontWeight = FontWeight.Bold)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { m ->
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cardBg).padding(12.dp)) {
                    Text("${m.senderName} (${m.senderMobile})", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(m.text, color = Color.LightGray)
                }
            }
        }
    }
}

@Composable
fun AdminPlansQrScreen(settings: AppPlanSettings, cardBg: Color, goldColor: Color, onSave: (AppPlanSettings) -> Unit, onBack: () -> Unit) {
    var upi by remember { mutableStateOf(settings.upiId) }
    var p1 by remember { mutableStateOf(settings.plan1MonthPrice.toString()) }
    var p2 by remember { mutableStateOf(settings.plan2MonthPrice.toString()) }
    var p3 by remember { mutableStateOf(settings.plan3MonthPrice.toString()) }
    var disc by remember { mutableStateOf(settings.discountPercent.toString()) }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Text("Plans, Discounts, UPI & QR", color = goldColor, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = upi, onValueChange = { upi = it }, label = { Text("UPI ID") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = p1, onValueChange = { p1 = it }, label = { Text("1M ₹") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = p2, onValueChange = { p2 = it }, label = { Text("2M ₹") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = p3, onValueChange = { p3 = it }, label = { Text("3M ₹") }, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(value = disc, onValueChange = { disc = it }, label = { Text("Discount % (e.g. 92)") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSave(settings.copy(upiId = upi, plan1MonthPrice = p1.toIntOrNull() ?: 49, plan2MonthPrice = p2.toIntOrNull() ?: 89, plan3MonthPrice = p3.toIntOrNull() ?: 129, discountPercent = disc.toIntOrNull() ?: 0)) },
            colors = ButtonDefaults.buttonColors(containerColor = goldColor), modifier = Modifier.fillMaxWidth()
        ) { Text("SAVE & APPLY NOW", color = Color.Black, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun AdminSocialLinksScreen(settings: AppPlanSettings, cardBg: Color, goldColor: Color, onSave: (AppPlanSettings) -> Unit, onBack: () -> Unit) {
    var fb by remember { mutableStateOf(settings.fbLink) }
    var yt by remember { mutableStateOf(settings.ytLink) }
    var wa by remember { mutableStateOf(settings.waLink) }
    var tg by remember { mutableStateOf(settings.tgLink) }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Text("Edit Social Media Links", color = goldColor, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = fb, onValueChange = { fb = it }, label = { Text("Facebook Link") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = yt, onValueChange = { yt = it }, label = { Text("YouTube Link") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = wa, onValueChange = { wa = it }, label = { Text("WhatsApp Link") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tg, onValueChange = { tg = it }, label = { Text("Telegram Link") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSave(settings.copy(fbLink = fb, ytLink = yt, waLink = wa, tgLink = tg)) },
            colors = ButtonDefaults.buttonColors(containerColor = goldColor), modifier = Modifier.fillMaxWidth()
        ) { Text("SAVE LINKS", color = Color.Black, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun AdminReferSettingsScreen(settings: AppPlanSettings, cardBg: Color, goldColor: Color, onSave: (AppPlanSettings) -> Unit, onBack: () -> Unit) {
    var newDays by remember { mutableStateOf(settings.newRiderBonusDays.toString()) }
    var oldDays by remember { mutableStateOf(settings.oldRiderBonusDays.toString()) }
    var trial by remember { mutableStateOf(settings.freeTrialDays.toString()) }
    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack) { Text("← Back", color = Color.White) }
        Text("Refer & Earn Settings", color = goldColor, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = newDays, onValueChange = { newDays = it }, label = { Text("New Rider Bonus Days") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = oldDays, onValueChange = { oldDays = it }, label = { Text("Old Rider Bonus Days") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = trial, onValueChange = { trial = it }, label = { Text("Free Trial Days (After Delete/New Signup)") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSave(settings.copy(newRiderBonusDays = newDays.toIntOrNull() ?: 5, oldRiderBonusDays = oldDays.toIntOrNull() ?: 5, freeTrialDays = trial.toIntOrNull() ?: 2)) },
            colors = ButtonDefaults.buttonColors(containerColor = goldColor), modifier = Modifier.fillMaxWidth()
        ) { Text("SAVE REFERRAL SETTINGS", color = Color.Black, fontWeight = FontWeight.Bold) }
    }
}
