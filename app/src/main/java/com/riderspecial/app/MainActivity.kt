package com.riderspecial.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val uiHandler = Handler(Looper.getMainLooper())

    private var isAdminMode = false
    private var inCallMode = false
    private var adminMuted = false
    private var riderSpeakerOn = true
    private var adminSpeakerOn = true
    private var callSeconds = 0

    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var recordedAudioFile: String? = null

    private lateinit var scrollContainer: ScrollView
    private lateinit var mainColumn: LinearLayout
    private var callTimerTextView: TextView? = null

    private val callTimerRunnable = object : Runnable {
        override fun run() {
            if (inCallMode) {
                callSeconds++
                val mins = callSeconds / 60
                val secs = callSeconds % 60
                callTimerTextView?.text = String.format(Locale.US, "⏱ %02d:%02d", mins, secs)
                uiHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val historyCleanupRunnable = object : Runnable {
        override fun run() {
            cleanupFourHourHistory()
            if (!isAdminMode) {
                renderScreen()
            }
            uiHandler.postDelayed(this, 60_000L)
        }
    }

    private val historyUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            cleanupFourHourHistory()
            renderScreen()
        }
    }

    private val pickQrImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString("admin_qr_uri", uri.toString()).apply()
            Toast.makeText(this, "QR image selected", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickChatPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            addChatMessage(sender = "RIDER", type = "PHOTO", body = uri.toString())
            renderScreen()
        }
    }

    private val requestPermsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains("repeat_tap_interval_ms")) {
            prefs.edit().putLong("repeat_tap_interval_ms", 185L).apply()
        }
        if (!prefs.contains("engine_active")) {
            prefs.edit().putBoolean("engine_active", true).apply()
        }
        if (!prefs.contains("auto_accept_enabled")) {
            prefs.edit().putBoolean("auto_accept_enabled", false).apply()
        }
        if (!prefs.contains("rider_name")) {
            prefs.edit().putString("rider_name", "Rahul Roy").apply()
        }
        if (!prefs.contains("rider_phone")) {
            prefs.edit().putString("rider_phone", "9954012345").apply()
        }
        if (!prefs.contains("rider_vehicle")) {
            prefs.edit().putString("rider_vehicle", "Bike").apply()
        }

        requestNeededPermissions()
        cleanupFourHourHistory()

        scrollContainer = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor("#070709"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 44)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        scrollContainer.addView(mainColumn)
        setContentView(scrollContainer)

        renderScreen()
        uiHandler.postDelayed(historyCleanupRunnable, 60_000L)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(RideAutoAcceptService.ACTION_HISTORY_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(historyUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(historyUpdateReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(historyUpdateReceiver)
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(callTimerRunnable)
        uiHandler.removeCallbacks(historyCleanupRunnable)
        stopRecordingInternal()
        releasePlayer()
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.MODIFY_AUDIO_SETTINGS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermsLauncher.launch(missing.toTypedArray())
        }
    }

    private fun renderScreen() {
        cleanupFourHourHistory()
        mainColumn.removeAllViews()

        if (isAdminMode) {
            renderAdminView()
        } else {
            renderRiderView()
        }
    }

    // ==================== ADMIN PANEL ====================

    private fun renderAdminView() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val totalRides = prefs.getInt("all_time_rides", 0)
        val todayRides = prefs.getInt("today_rides", 0)
        val allTimeEarning = prefs.getString("all_time_earning_str", "0")?.toDoubleOrNull() ?: 0.0
        val todayEarning = prefs.getString("today_earning_str", "0")?.toDoubleOrNull() ?: 0.0
        val totalRiders = prefs.getInt("total_riders_count", 0)
        val onlineRiders = prefs.getInt("online_riders_count", 0)
        val offlineRiders = maxOf(0, totalRiders - onlineRiders)

        // Top Bar: ADMIN | Captain Smart Pro | CALL ON/OFF | Menu (⋮)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val adminBadgeBtn = makeGoldButton("🛡 ADMIN", "#1E190C", "#D4AF37") {
            isAdminMode = false
            stopCallIfActive()
            renderScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 10 }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val appTitle = TextView(this).apply {
            text = "Captain Smart Pro"
            setTextColor(Color.parseColor("#F5C427"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val subTitle = TextView(this).apply {
            text = "Admin Panel\n• Dibrugarh Fleet"
            setTextColor(Color.parseColor("#D4D4D8"))
            textSize = 12f
        }

        titleCol.addView(appTitle)
        titleCol.addView(subTitle)

        val callToggleBtn = makeGoldButton(
            text = if (inCallMode) "📞 CALL OFF" else "📞 CALL ON",
            bgHex = if (inCallMode) "#7F1D1D" else "#D9A71A",
            borderHex = if (inCallMode) "#F87171" else "#FDE047"
        ) {
            if (inCallMode) {
                stopCallIfActive()
                renderScreen()
            } else {
                startOnlineCall(isAdminSide = true)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
        }

        val menuBtn = makeGoldButton("⋮", "#1A160B", "#D4AF37") { view ->
            showAdminOverflowMenu(view)
        }

        topRow.addView(adminBadgeBtn)
        topRow.addView(titleCol)
        topRow.addView(callToggleBtn)
        topRow.addView(menuBtn)
        mainColumn.addView(topRow)

        if (inCallMode) {
            mainColumn.addView(build3DCallingBox(isAdminSide = true))
        }

        // Alerts
        val chatItems = getJsonArray(prefs, "live_chat_messages")
        val audioAlertCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        val audioAlertTv = TextView(this).apply {
            text = if (chatItems.length() > 0) {
                "✉ Rider Audio & Message Alerts (${chatItems.length()} • Tap to open)"
            } else {
                "✉ Rider Audio & Message Alerts: None"
            }
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setOnClickListener { showAdminRiderChatDialog() }
        }
        audioAlertCard.addView(audioAlertTv)
        mainColumn.addView(audioAlertCard)

        val paymentCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        val paymentTv = TextView(this).apply {
            text = "🔔 Payment Alerts: No pending payment requests"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        }
        paymentCard.addView(paymentTv)
        mainColumn.addView(paymentCard)

        // Riders Count Row
        val ridersRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        ridersRow.addView(makeStatCard("👥 Total Riders", totalRiders.toString(), "Tap List", "#F5C427").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        ridersRow.addView(makeStatCard("● Online Riders", onlineRiders.toString(), "Tap Online", "#4ADE80").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 4
                marginEnd = 4
            }
        })
        ridersRow.addView(makeStatCard("● Offline Riders", offlineRiders.toString(), "Tap All", "#A1A1AA").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })
        mainColumn.addView(ridersRow)

        // Earning & Rides Row
        val earnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        earnRow.addView(
            makeStatCard("💰 Total Earning", "₹${formatCleanAmount(allTimeEarning)}", "All-Time", "#F5C427").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
            }
        )
        earnRow.addView(
            makeStatCard("🏍 Total Rides", totalRides.toString(), "All-Time Accepted", "#F87171").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
            }
        )
        mainColumn.addView(earnRow)

        // Today's Summary
        val summaryCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        summaryCard.addView(TextView(this).apply {
            text = "📊 Today's Summary"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        summaryCard.addView(TextView(this).apply {
            text = "Today Rides: $todayRides  |  Earnings: ₹${formatCleanAmount(todayEarning)}"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 13f
            setPadding(0, 6, 0, 2)
        })
        summaryCard.addView(TextView(this).apply {
            text = "All-Time Accepted Rides: $totalRides  |  Total Earning: ₹${formatCleanAmount(allTimeEarning)}"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 13f
        })
        mainColumn.addView(summaryCard)

        // Send Message to All Riders (30m)
        val msgCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        msgCard.addView(TextView(this).apply {
            text = "📢 Send Message to All Riders (30m)"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        val msgInput = EditText(this).apply {
            hint = "Type your message here..."
            setHintTextColor(Color.parseColor("#A1A1AA"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0A0A0D"))
            setPadding(16, 14, 16, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        val msgBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        val sendBtn = makeGoldButton("✉ SEND MESSAGE", "#221C0D", "#D4AF37") {
            val txt = msgInput.text.toString().trim()
            if (txt.isNotEmpty()) {
                prefs.edit()
                    .putString("admin_notice_30m", txt)
                    .putLong("admin_notice_30m_ts", System.currentTimeMillis())
                    .apply()
                msgInput.setText("")
                Toast.makeText(this, "Sent to all riders (30m)", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        }
        val allRidersBtn = makeGoldButton("👥 ALL RIDERS", "#221C0D", "#D4AF37") {
            Toast.makeText(this, "Total Riders: $totalRiders", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        }
        msgBtnRow.addView(sendBtn)
        msgBtnRow.addView(allRidersBtn)
        msgCard.addView(msgInput)
        msgCard.addView(msgBtnRow)
        mainColumn.addView(msgCard)

        mainColumn.addView(buildSocialLinksCard(prefs))
    }

    private fun showAdminOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Subscription (Days +/-)")
        popup.menu.add(0, 2, 1, "Refer & Earn Settings")
        popup.menu.add(0, 3, 2, "Plan Prices, Discounts & UPI")
        popup.menu.add(0, 4, 3, "Free Trial Days")
        popup.menu.add(0, 5, 4, "Edit About Text")
        popup.menu.add(0, 6, 5, "Rider Chat & Voice Listen")
        popup.menu.add(0, 7, 6, "All Riders Message (30m)")
        popup.menu.add(0, 8, 7, "Block / Unblock Rider")
        popup.menu.add(0, 9, 8, "QR Code & Social Links")
        popup.menu.add(0, 10, 9, "Reset Login (Fresh Account)")
        popup.menu.add(0, 11, 10, "Language")
        popup.menu.add(0, 12, 11, "Rider Panel")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showSubscriptionManagerDialog()
                2 -> showReferSettingsDialog()
                3 -> showPlanUpiDialog()
                4 -> showFreeTrialDialog()
                5 -> showEditAboutDialog()
                6 -> showAdminRiderChatDialog()
                7 -> showAllRiders30mDialog()
                8 -> showBlockRiderDialog()
                9 -> showQrAndSocialDialog()
                10 -> {
                    getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
                        .edit().putBoolean("profile_created", false).apply()
                    isAdminMode = false
                    renderScreen()
                }
                11 -> showLanguageDialog()
                12 -> {
                    isAdminMode = false
                    stopCallIfActive()
                    renderScreen()
                }
            }
            true
        }
        popup.show()
    }

    // ==================== RIDER PANEL ====================

    private fun renderRiderView() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val riderName = prefs.getString("rider_name", "Rahul Roy") ?: "Rahul Roy"
        val riderPhone = prefs.getString("rider_phone", "9954012345") ?: "9954012345"
        val riderVehicle = prefs.getString("rider_vehicle", "Bike") ?: "Bike"
        val totalRides = prefs.getInt("all_time_rides", 0)
        val totalEarning = prefs.getString("all_time_earning_str", "0")?.toDoubleOrNull() ?: 0.0
        val engineActive = prefs.getBoolean("engine_active", true)
        val autoAcceptOn = prefs.getBoolean("auto_accept_enabled", false)
        val parcelOn = prefs.getBoolean("parcel_mode_enabled", false)

        // Header Row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val adminLockBtn = makeGoldButton("🛡 ADMIN", "#1E190C", "#D4AF37") {
            promptAdminHiddenPasswordThenWifeName()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
        }

        val vehicleBadge = makeGoldCard("#14120B", "#D4AF37").apply {
            setPadding(12, 10, 12, 10)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
        }
        vehicleBadge.addView(TextView(this).apply {
            text = "🏍"
            textSize = 20f
        })

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(this).apply {
            text = "Captain Smart Pro"
            setTextColor(Color.parseColor("#F5C427"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        })
        infoCol.addView(TextView(this).apply {
            text = "$riderName • $riderPhone • $riderVehicle"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 12f
        })
        infoCol.addView(TextView(this).apply {
            text = "● Admin Online"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        })

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        val menuBtn = makeGoldButton("⋮", "#1A160B", "#D4AF37") { view ->
            showRiderOverflowMenu(view)
        }
        val daysLeftTv = TextView(this).apply {
            text = "⏳ ${prefs.getInt("plan_days_left", 3)}d left"
            setTextColor(Color.parseColor("#F5C427"))
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 4, 0, 0)
        }
        rightCol.addView(menuBtn)
        rightCol.addView(daysLeftTv)

        headerRow.addView(adminLockBtn)
        headerRow.addView(vehicleBadge)
        headerRow.addView(infoCol)
        headerRow.addView(rightCol)
        mainColumn.addView(headerRow)

        if (inCallMode) {
            mainColumn.addView(build3DCallingBox(isAdminSide = false))
        }

        // Target Bar
        val targetCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        targetCard.addView(TextView(this).apply {
            text = "Rides Accepted: $totalRides   |   Total Earning: ₹${formatCleanAmount(totalEarning)}   |   Target: ₹2000"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        })
        mainColumn.addView(targetCard)

        // Accepted & Earning Cards
        val statRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        statRow.addView(makeStatCard("🏍 Total Rides Accepted", totalRides.toString(), "Your Rides", "#F87171").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        statRow.addView(makeStatCard("💰 Total Earning", "₹${formatCleanAmount(totalEarning)}", "Your Income", "#F5C427").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })
        mainColumn.addView(statRow)

        // System Shortcuts
        val sysCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        sysCard.addView(TextView(this).apply {
            text = "⚙ Acc: ${if (engineActive) "ON" else "OFF"}  |  Ov: ${if (Settings.canDrawOverlays(this@MainActivity)) "ON" else "OFF"}  |  🔋 Battery (Opt)"
            setTextColor(Color.parseColor("#F5C427"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        })
        val sysBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        sysBtnRow.addView(makeGoldButton("DOWNLOADED APPS", "#1B170C", "#B69121") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 4 }
        })
        sysBtnRow.addView(makeGoldButton("BATTERY SETTINGS", "#1B170C", "#B69121") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 4
                marginEnd = 4
            }
        })
        sysBtnRow.addView(makeGoldButton("DISPLAY OVER APPS", "#1B170C", "#B69121") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 4 }
        })
        sysCard.addView(sysBtnRow)
        mainColumn.addView(sysCard)

        // Dispatcher & Auto-Accept Card
        val dispCard = makeGoldCard("#12110C", "#D4AF37").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        val dispTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dispInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        dispInfo.addView(TextView(this).apply {
            text = "⚡ Captain Smart Pro"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        dispInfo.addView(TextView(this).apply {
            text = "Dibrugarh Fleet Dispatcher ($riderVehicle)"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 12f
        })
        dispInfo.addView(TextView(this).apply {
            text = if (engineActive) "● Engine Active (185ms Retry)" else "❚❚ Standby (Open ⋮ to Activate Engine)"
            setTextColor(if (engineActive) Color.parseColor("#4ADE80") else Color.parseColor("#F5C427"))
            textSize = 12f
            setPadding(0, 4, 0, 2)
        })
        dispInfo.addView(TextView(this).apply {
            text = "GPS: Ready"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12f
        })

        val autoToggleBtn = makeGoldButton(
            text = if (autoAcceptOn) "⚡ AUTO ACCEPT\nON" else "⚡ AUTO ACCEPT\nOFF",
            bgHex = if (autoAcceptOn) "#14532D" else "#1E190C",
            borderHex = if (autoAcceptOn) "#4ADE80" else "#D4AF37"
        ) {
            val nextVal = !autoAcceptOn
            prefs.edit().putBoolean("auto_accept_enabled", nextVal).apply()
            renderScreen()
        }
        dispTop.addView(dispInfo)
        dispTop.addView(autoToggleBtn)
        dispCard.addView(dispTop)
        mainColumn.addView(dispCard)

        // Live Location & Parcel Row
        val locParcelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }
        locParcelRow.addView(makeGoldButton("📍 SHARE LIVE LOCATION", "#19150B", "#B69121") {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Rider $riderName ($riderPhone) live status active via Captain Smart Pro.")
            }
            startActivity(Intent.createChooser(shareIntent, "Share Location"))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        locParcelRow.addView(makeGoldButton(
            text = if (parcelOn) "📦 PARCEL: ON" else "📦 PARCEL: OFF",
            bgHex = if (parcelOn) "#14532D" else "#19150B",
            borderHex = if (parcelOn) "#4ADE80" else "#B69121"
        ) {
            prefs.edit().putBoolean("parcel_mode_enabled", !parcelOn).apply()
            renderScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })
        mainColumn.addView(locParcelRow)

        // Rider Ride Rules Card
        val pickupKmVal = prefs.getString("max_pickup_km", "1.0") ?: "1.0"
        val dropKmVal = prefs.getString("max_drop_km", "4.0") ?: "4.0"
        val minFareVal = prefs.getString("min_fare_value", "100") ?: "100"
        val pickupOn = prefs.getBoolean("filter_pickup_enabled", false)
        val dropOn = prefs.getBoolean("filter_drop_enabled", false)
        val fareOn = prefs.getBoolean("filter_min_fare_enabled", true)
        val aiHelpOn = prefs.getBoolean("ai_help_enabled", true)
        val onlyRapidoOn = prefs.getBoolean("filter_only_rapido", false)
        val ttsOn = prefs.getBoolean("play_sound_tts", true)

        val rulesCard = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        rulesCard.addView(TextView(this).apply {
            text = "🎯 Rider Ride Rules (On/Off Per Filter)"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        rulesCard.addView(TextView(this).apply {
            text = "Pickup $pickupKmVal (${if (pickupOn) "ON" else "OFF"}) • Drop $dropKmVal (${if (dropOn) "ON" else "OFF"}) • Min Fare >= ₹$minFareVal (${if (fareOn) "ON" else "OFF"})"
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 12f
            setPadding(0, 4, 0, 10)
        })

        val actionPair = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        actionPair.addView(makeGoldButton("⚡ OPEN RIDE MODE", "#1A160B", "#B69121") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        actionPair.addView(makeGoldButton("💡 AI HELP (3/3)", "#1A160B", "#B69121") {
            showAboutDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })
        rulesCard.addView(actionPair)

        val pickupEdit = makeSmallRuleBox(pickupKmVal)
        rulesCard.addView(makeRuleSwitchRow("📍 Pickup (Km)", pickupEdit, pickupOn) { checked ->
            prefs.edit().putBoolean("filter_pickup_enabled", checked).apply()
        })

        val dropEdit = makeSmallRuleBox(dropKmVal)
        rulesCard.addView(makeRuleSwitchRow("🏁 Drop / Trip (Km)", dropEdit, dropOn) { checked ->
            prefs.edit().putBoolean("filter_drop_enabled", checked).apply()
        })

        val fareEdit = makeSmallRuleBox(minFareVal)
        rulesCard.addView(makeRuleSwitchRow("💰 Min Fare (₹)", fareEdit, fareOn) { checked ->
            prefs.edit().putBoolean("filter_min_fare_enabled", checked).apply()
        })

        rulesCard.addView(makeSimpleSwitchRow("🤖 AI Help", aiHelpOn) { checked ->
            prefs.edit().putBoolean("ai_help_enabled", checked).apply()
        })
        rulesCard.addView(makeSimpleSwitchRow("⚡ Only Rapido", onlyRapidoOn) { checked ->
            prefs.edit().putBoolean("filter_only_rapido", checked).apply()
        })
        rulesCard.addView(makeSimpleSwitchRow("🔊 Play Sound / TTS", ttsOn) { checked ->
            prefs.edit().putBoolean("play_sound_tts", checked).apply()
        })

        val savePrefsBtn = makeGoldButton("💾 SAVE RIDER PREFERENCES", "#15803D", "#4ADE80") {
            prefs.edit()
                .putString("max_pickup_km", pickupEdit.text.toString().trim().ifEmpty { "1.0" })
                .putString("max_drop_km", dropEdit.text.toString().trim().ifEmpty { "4.0" })
                .putString("min_fare_value", fareEdit.text.toString().trim().ifEmpty { "100" })
                .apply()
            Toast.makeText(this, "Rider preferences saved", Toast.LENGTH_SHORT).show()
            renderScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        rulesCard.addView(savePrefsBtn)
        mainColumn.addView(rulesCard)

        // 4-Hour Accepted Ride History Panel (Pickup Km, Drop Km, Amount, Receive & Drop Route)
        mainColumn.addView(buildFourHourHistoryCard(prefs))

        mainColumn.addView(buildSocialLinksCard(prefs))
    }

    private fun buildFourHourHistoryCard(prefs: android.content.SharedPreferences): View {
        val historyArr = getJsonArray(prefs, "rider_history_4h")
        val card = makeGoldCard("#12110C", "#D4AF37").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        card.addView(TextView(this).apply {
            text = "🕒 4-Hour Accepted Ride History"
            setTextColor(Color.parseColor("#F5C427"))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = "Shows Pickup Km, Drop Km, Amount, Pickup & Drop Details (Auto-clears after 4h)"
            setTextColor(Color.parseColor("#D4D4D8"))
            textSize = 12f
            setPadding(0, 4, 0, 8)
        })

        if (historyArr.length() == 0) {
            card.addView(TextView(this).apply {
                text = "No accepted rides in the last 4 hours."
                setTextColor(Color.parseColor("#A1A1AA"))
                textSize = 13f
                setPadding(0, 6, 0, 6)
            })
        } else {
            for (i in 0 until historyArr.length()) {
                val obj = historyArr.optJSONObject(i) ?: continue
                val amt = obj.optDouble("amount", 0.0)
                val pKm = obj.optDouble("pickupKm", 0.0)
                val dKm = obj.optDouble("dropKm", 0.0)
                val rawText = obj.optString("rawText", "")

                val rowBox = makeGoldCard("#0B0B0F", "#524313").apply {
                    setPadding(14, 12, 14, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 8 }
                }
                rowBox.addView(TextView(this).apply {
                    text = "Amount: ₹${formatCleanAmount(amt)}   |   Pickup: ${pKm} km   |   Drop: ${dKm} km"
                    setTextColor(Color.parseColor("#4ADE80"))
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                })
                rowBox.addView(TextView(this).apply {
                    text = rawText
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    setPadding(0, 4, 0, 0)
                })
                card.addView(rowBox)
            }
        }
        return card
    }

    private fun showRiderOverflowMenu(anchor: View) {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val engineActive = prefs.getBoolean("engine_active", true)

        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "● Status: Admin Online")
        popup.menu.add(0, 2, 1, "📞 Admin Call")
        popup.menu.add(0, 3, 2, if (engineActive) "■ Deactivate Engine" else "▶ Activate Engine")
        popup.menu.add(0, 4, 3, "🎁 Refer & Earn")
        popup.menu.add(0, 5, 4, "🏷 Subscription Plan")
        popup.menu.add(0, 6, 5, "⚙ Downloaded Apps Accessibility")
        popup.menu.add(0, 7, 6, "🔋 Battery Settings")
        popup.menu.add(0, 8, 7, "⚙ Settings")
        popup.menu.add(0, 9, 8, "🌐 Language")
        popup.menu.add(0, 10, 9, "💬 Live Chat")
        popup.menu.add(0, 11, 10, "📱 Social Links")
        popup.menu.add(0, 12, 11, "ℹ About")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> Toast.makeText(this, "Admin is Online", Toast.LENGTH_SHORT).show()
                2 -> startOnlineCall(isAdminSide = false)
                3 -> {
                    prefs.edit().putBoolean("engine_active", !engineActive).apply()
                    renderScreen()
                }
                4 -> showReferEarnDialog(prefs)
                5 -> showSubscriptionPlansDialog(prefs)
                6 -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                7 -> startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                8 -> Toast.makeText(this, "Adjust rules below and tap Save Rider Preferences", Toast.LENGTH_SHORT).show()
                9 -> showLanguageDialog()
                10 -> showRiderLiveChatDialog()
                11 -> showSocialLinksDialog(prefs)
                12 -> showAboutDialog()
            }
            true
        }
        popup.show()
    }

    // ==================== SECURITY: HIDDEN PASSWORD + WIFE NAME ====================

    private fun promptAdminHiddenPasswordThenWifeName() {
        val passInput = EditText(this).apply {
            hint = "Enter Admin Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
        }

        AlertDialog.Builder(this)
            .setTitle("🛡 Admin Login")
            .setView(passInput)
            .setPositiveButton("UNLOCK") { _, _ ->
                val enteredPass = passInput.text.toString().trim()
                if (enteredPass == "dinakeot1990") {
                    promptWifeNameSecurityCheck()
                } else {
                    Toast.makeText(this, "Invalid password", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun promptWifeNameSecurityCheck() {
        val wifeInput = EditText(this).apply {
            hint = "What is your wife name?"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
        }

        AlertDialog.Builder(this)
            .setTitle("🔐 Security Check")
            .setMessage("What is your wife name?")
            .setView(wifeInput)
            .setPositiveButton("VERIFY") { _, _ ->
                val normalized = wifeInput.text.toString()
                    .trim()
                    .lowercase(Locale.ROOT)
                    .replace(Regex("\\s+"), " ")
                if (normalized == "bobita gowala keot") {
                    isAdminMode = true
                    renderScreen()
                } else {
                    Toast.makeText(this, "Security answer did not match", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    // ==================== 3D CALLING UI (SHOWN ONLY WHEN CALLING) ====================

    private fun startOnlineCall(isAdminSide: Boolean) {
        inCallMode = true
        callSeconds = 0
        adminMuted = false
        riderSpeakerOn = true
        adminSpeakerOn = true
        applyCallAudioState()
        uiHandler.removeCallbacks(callTimerRunnable)
        uiHandler.postDelayed(callTimerRunnable, 1000L)
        renderScreen()
    }

    private fun stopCallIfActive() {
        inCallMode = false
        callSeconds = 0
        adminMuted = false
        uiHandler.removeCallbacks(callTimerRunnable)
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_NORMAL
        audioManager.isMicrophoneMute = false
        renderScreen()
    }

    private fun applyCallAudioState() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        val useSpeaker = if (isAdminMode) adminSpeakerOn else riderSpeakerOn
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = useSpeaker
        if (isAdminMode) {
            audioManager.isMicrophoneMute = adminMuted
        }
    }

    private fun build3DCallingBox(isAdminSide: Boolean): View {
        val box3D = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 20, 22, 20)
            elevation = 18f
            translationZ = 10f
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#1D1606"),
                    Color.parseColor("#3B2B08"),
                    Color.parseColor("#141005")
                )
            ).apply {
                cornerRadius = 26f * resources.displayMetrics.density
                setStroke((3 * resources.displayMetrics.density).toInt(), Color.parseColor("#FFD700"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val header = TextView(this).apply {
            text = "🎧 LIVE ONLINE CALL (Private • No Number)"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val timerTv = TextView(this).apply {
            val mins = callSeconds / 60
            val secs = callSeconds % 60
            text = String.format(Locale.US, "⏱ %02d:%02d", mins, secs)
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 14)
        }
        callTimerTextView = timerTv

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val speakerCurrent = if (isAdminSide) adminSpeakerOn else riderSpeakerOn
        val speakerBtn = makeGoldButton(
            text = if (speakerCurrent) "🔊 Loudspeaker: ON" else "🔈 Loudspeaker: OFF",
            bgHex = if (speakerCurrent) "#14532D" else "#1E293B",
            borderHex = "#4ADE80"
        ) {
            if (isAdminSide) {
                adminSpeakerOn = !adminSpeakerOn
            } else {
                riderSpeakerOn = !riderSpeakerOn
            }
            applyCallAudioState()
            renderScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 6
            }
        }
        btnRow.addView(speakerBtn)

        if (isAdminSide) {
            val muteBtn = makeGoldButton(
                text = if (adminMuted) "🔇 Unmute" else "🎤 Mute",
                bgHex = if (adminMuted) "#7F1D1D" else "#27272A",
                borderHex = "#FACC15"
            ) {
                adminMuted = !adminMuted
                applyCallAudioState()
                renderScreen()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 6
                    marginEnd = 6
                }
            }
            btnRow.addView(muteBtn)
        }

        val hangupBtn = makeGoldButton("✖ End", "#991B1B", "#F87171") {
            stopCallIfActive()
            renderScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        btnRow.addView(hangupBtn)

        box3D.addView(header)
        box3D.addView(timerTv)
        box3D.addView(btnRow)
        return box3D
    }

    // ==================== DIALOGS & HELPERS ====================

    private fun showSubscriptionManagerDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val riderIdEdit = EditText(this).apply {
            setText(prefs.getString("rider_phone", "9954012345"))
            setTextColor(Color.WHITE)
        }
        val daysEdit = EditText(this).apply {
            setText("30")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setTextColor(Color.WHITE)
        }
        val amtEdit = EditText(this).apply {
            setText("49")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextColor(Color.WHITE)
        }
        container.addView(TextView(this).apply { text = "Rider ID (Mobile Number):"; setTextColor(Color.LTGRAY) })
        container.addView(riderIdEdit)
        container.addView(TextView(this).apply { text = "Set Plan Days (e.g. 30/90 or -10):"; setTextColor(Color.LTGRAY) })
        container.addView(daysEdit)
        container.addView(TextView(this).apply { text = "Amount Received (₹):"; setTextColor(Color.LTGRAY) })
        container.addView(amtEdit)

        AlertDialog.Builder(this)
            .setTitle("💳 Subscription Manager (+/-)")
            .setView(container)
            .setPositiveButton("APPROVE & APPLY") { _, _ ->
                val deltaDays = daysEdit.text.toString().trim().toIntOrNull() ?: 0
                val receivedAmt = amtEdit.text.toString().trim().toDoubleOrNull() ?: 0.0
                val nextDays = maxOf(0, prefs.getInt("plan_days_left", 3) + deltaDays)
                val nextAllTime = (prefs.getString("all_time_earning_str", "0")?.toDoubleOrNull() ?: 0.0) + receivedAmt
                val nextToday = (prefs.getString("today_earning_str", "0")?.toDoubleOrNull() ?: 0.0) + receivedAmt
                prefs.edit()
                    .putInt("plan_days_left", nextDays)
                    .putString("all_time_earning_str", formatCleanAmount(nextAllTime))
                    .putString("today_earning_str", formatCleanAmount(nextToday))
                    .apply()
                renderScreen()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showReferSettingsDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val sw = Switch(this).apply {
            text = "Enable Refer & Earn Program"
            isChecked = prefs.getBoolean("refer_enabled", true)
            setTextColor(Color.WHITE)
        }
        val refDays = EditText(this).apply {
            setText(prefs.getString("refer_bonus_days", "5"))
            setTextColor(Color.WHITE)
        }
        val joinDays = EditText(this).apply {
            setText(prefs.getString("join_bonus_days", "5"))
            setTextColor(Color.WHITE)
        }
        box.addView(sw)
        box.addView(TextView(this).apply { text = "Referrer Rider Bonus Days:"; setTextColor(Color.LTGRAY) })
        box.addView(refDays)
        box.addView(TextView(this).apply { text = "New Joining Rider Bonus Days:"; setTextColor(Color.LTGRAY) })
        box.addView(joinDays)

        AlertDialog.Builder(this)
            .setTitle("🎁 Refer & Earn Settings")
            .setView(box)
            .setPositiveButton("SAVE REFER SETTINGS") { _, _ ->
                prefs.edit()
                    .putBoolean("refer_enabled", sw.isChecked)
                    .putString("refer_bonus_days", refDays.text.toString().trim().ifEmpty { "5" })
                    .putString("join_bonus_days", joinDays.text.toString().trim().ifEmpty { "5" })
                    .apply()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showPlanUpiDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val upiEdit = EditText(this).apply {
            setText(prefs.getString("admin_upi_id", "9954681428@naviaxis"))
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this)
            .setTitle("🏷 Plan Prices, Discounts & UPI")
            .setMessage("1 Month: ₹49 | 2 Months: ₹70 | 3 Months: ₹99")
            .setView(upiEdit)
            .setPositiveButton("SAVE") { _, _ ->
                prefs.edit().putString("admin_upi_id", upiEdit.text.toString().trim()).apply()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showFreeTrialDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val trialEdit = EditText(this).apply {
            setText(prefs.getInt("plan_days_left", 3).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this)
            .setTitle("⏳ Free Trial Manager")
            .setView(trialEdit)
            .setPositiveButton("SAVE") { _, _ ->
                val d = trialEdit.text.toString().trim().toIntOrNull() ?: 3
                prefs.edit().putInt("plan_days_left", d).apply()
                renderScreen()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showEditAboutDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val defaultAbout = prefs.getString(
            "custom_about_text",
            "Captain Smart Pro — Companion for Every Rider\n\n1. Rules & Auto Accept\n• Open Settings > Accessibility > Downloaded apps > Captain Smart Pro and turn it ON.\n• Set Pickup (Km), Drop (Km), Min Fare (₹), and Parcel mode cleanly while display is ON.\n\n2. Battery & GPS Settings\n• Keep Phone Location (GPS) ON and set Battery Saver to No Restrictions so background service never stops."
        ) ?: ""
        val edit = EditText(this).apply {
            setText(defaultAbout)
            setTextColor(Color.WHITE)
            minLines = 6
        }
        AlertDialog.Builder(this)
            .setTitle("✏ Edit About Section (For Riders)")
            .setView(edit)
            .setPositiveButton("SAVE ABOUT") { _, _ ->
                prefs.edit().putString("custom_about_text", edit.text.toString()).apply()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showAllRiders30mDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val edit = EditText(this).apply {
            hint = "Message for all riders (30m)..."
            setTextColor(Color.WHITE)
        }
        AlertDialog.Builder(this)
            .setTitle("📢 All Riders Message (30m)")
            .setView(edit)
            .setPositiveButton("SEND") { _, _ ->
                val t = edit.text.toString().trim()
                if (t.isNotEmpty()) {
                    prefs.edit()
                        .putString("admin_notice_30m", t)
                        .putLong("admin_notice_30m_ts", System.currentTimeMillis())
                        .apply()
                }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showBlockRiderDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val idEdit = EditText(this).apply {
            setText(prefs.getString("rider_phone", "9954012345"))
            setTextColor(Color.WHITE)
        }
        val blockSw = Switch(this).apply {
            text = "Block Rider Access"
            isChecked = prefs.getBoolean("rider_blocked", false)
            setTextColor(Color.WHITE)
        }
        box.addView(idEdit)
        box.addView(blockSw)
        AlertDialog.Builder(this)
            .setTitle("🛡 Block / Unblock Rider")
            .setView(box)
            .setPositiveButton("APPLY") { _, _ ->
                prefs.edit().putBoolean("rider_blocked", blockSw.isChecked).apply()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showQrAndSocialDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val upiEdit = EditText(this).apply {
            hint = "UPI / Rider Payment QR"
            setText(prefs.getString("admin_upi_id", "9954681428@naviaxis"))
            setTextColor(Color.WHITE)
        }
        val qrBtn = Button(this).apply {
            text = "📱 SELECT MY QR CODE IMAGE"
            setOnClickListener { pickQrImageLauncher.launch("image/*") }
        }
        val fbEdit = EditText(this).apply {
            hint = "Facebook Link"
            setText(prefs.getString("social_fb", ""))
            setTextColor(Color.WHITE)
        }
        val waEdit = EditText(this).apply {
            hint = "WhatsApp Link"
            setText(prefs.getString("social_wa", ""))
            setTextColor(Color.WHITE)
        }
        val tgEdit = EditText(this).apply {
            hint = "Telegram Link"
            setText(prefs.getString("social_tg", "https://t.me/captain_smart_pro"))
            setTextColor(Color.WHITE)
        }
        val ytEdit = EditText(this).apply {
            hint = "YouTube Link"
            setText(prefs.getString("social_yt", ""))
            setTextColor(Color.WHITE)
        }
        box.addView(upiEdit)
        box.addView(qrBtn)
        box.addView(fbEdit)
        box.addView(waEdit)
        box.addView(tgEdit)
        box.addView(ytEdit)

        AlertDialog.Builder(this)
            .setTitle("📱 QR Code & Social Links")
            .setView(box)
            .setPositiveButton("SAVE QR & SOCIAL LINKS") { _, _ ->
                prefs.edit()
                    .putString("admin_upi_id", upiEdit.text.toString().trim())
                    .putString("social_fb", fbEdit.text.toString().trim())
                    .putString("social_wa", waEdit.text.toString().trim())
                    .putString("social_tg", tgEdit.text.toString().trim())
                    .putString("social_yt", ytEdit.text.toString().trim())
                    .apply()
                renderScreen()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showAdminRiderChatDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val riderIdTv = TextView(this).apply {
            text = prefs.getString("rider_phone", "9954012345")
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        val onlineCallBtn = Button(this).apply {
            text = "🎙 ONLINE CALL RIDER"
            setOnClickListener {
                startOnlineCall(isAdminSide = true)
            }
        }
        val replyEdit = EditText(this).apply {
            hint = "Reply to rider..."
            setTextColor(Color.WHITE)
        }
        val messages = getJsonArray(prefs, "live_chat_messages")
        val logTv = TextView(this).apply {
            val sb = StringBuilder()
            for (i in 0 until messages.length()) {
                val m = messages.optJSONObject(i) ?: continue
                sb.append("[${m.optString("sender")}] ${m.optString("type")}: ${m.optString("body")}\n")
            }
            text = if (sb.isEmpty()) "No messages yet." else sb.toString()
            setTextColor(Color.parseColor("#E4E4E7"))
            setPadding(0, 8, 0, 8)
        }

        box.addView(riderIdTv)
        box.addView(onlineCallBtn)
        box.addView(logTv)
        box.addView(replyEdit)

        AlertDialog.Builder(this)
            .setTitle("💬 Rider Chat & Voice Listen")
            .setView(box)
            .setPositiveButton("SEND REPLY") { _, _ ->
                val r = replyEdit.text.toString().trim()
                if (r.isNotEmpty()) {
                    addChatMessage(sender = "ADMIN", type = "TEXT", body = r)
                }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showRiderLiveChatDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val messages = getJsonArray(prefs, "live_chat_messages")
        val logTv = TextView(this).apply {
            val sb = StringBuilder()
            for (i in 0 until messages.length()) {
                val m = messages.optJSONObject(i) ?: continue
                sb.append("[${m.optString("sender")}] ${m.optString("type")}: ${m.optString("body")}\n")
            }
            text = if (sb.isEmpty()) "No messages yet." else sb.toString()
            setTextColor(Color.WHITE)
        }
        val input = EditText(this).apply {
            hint = "Type or speak message..."
            setTextColor(Color.WHITE)
        }
        val recBtn = Button(this).apply {
            text = if (isRecording) "⏹ STOP RECORDING" else "🎙 RECORDING AUDIO"
            setOnClickListener {
                if (!isRecording) {
                    startRecordingInternal()
                    text = "⏹ STOP RECORDING"
                } else {
                    val saved = stopRecordingInternal()
                    text = "🎙 RECORDING AUDIO"
                    if (!saved.isNullOrEmpty()) {
                        addChatMessage(sender = "RIDER", type = "AUDIO", body = saved)
                        Toast.makeText(this@MainActivity, "Voice attached", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        val photoBtn = Button(this).apply {
            text = "📷 ATTACH PHOTO"
            setOnClickListener { pickChatPhotoLauncher.launch("image/*") }
        }

        box.addView(logTv)
        box.addView(input)
        box.addView(recBtn)
        box.addView(photoBtn)

        AlertDialog.Builder(this)
            .setTitle("💬 Live Chat")
            .setView(box)
            .setPositiveButton("SEND") { _, _ ->
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    addChatMessage(sender = "RIDER", type = "TEXT", body = txt)
                }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showSubscriptionPlansDialog(prefs: android.content.SharedPreferences) {
        val upi = prefs.getString("admin_upi_id", "9954681428@naviaxis") ?: "9954681428@naviaxis"
        val riderName = prefs.getString("rider_name", "Rahul Roy") ?: "Rahul Roy"
        val riderPhone = prefs.getString("rider_phone", "9954012345") ?: "9954012345"

        val msg = "Selected: 1 Month (₹49) • UPI: $upi\n\n" +
            "• 1 Month Plan — ₹49 (SAVE 35% • ₹1.63/day)\n" +
            "• 2 Months Plan — ₹70 (SAVE 55% • ₹1.17/day)\n" +
            "• 3 Months Plan — ₹99 (SAVE 75% • ₹1.10/day)\n\n" +
            "$riderName ($riderPhone)\nUPI ID: $upi"

        AlertDialog.Builder(this)
            .setTitle("🏷 Subscription Plan (Advance Recharge)")
            .setMessage(msg)
            .setPositiveButton("✔ NOTIFY ADMIN FOR RECHARGE") { _, _ ->
                addChatMessage(sender = "RIDER", type = "PAYMENT", body = "Recharge request sent ($riderPhone)")
                Toast.makeText(this, "Admin notified for recharge", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showReferEarnDialog(prefs: android.content.SharedPreferences) {
        val code = prefs.getString("rider_phone", "9954012345") ?: "9954012345"
        AlertDialog.Builder(this)
            .setTitle("🎁 REFER & EARN PROGRAM")
            .setMessage("Your Referral Code: $code\nAapko Milega: +5 Days Bonus\nNew Rider Ko: +5 Days Bonus")
            .setPositiveButton("COPY CODE") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Referral Code", code))
                Toast.makeText(this, "Code copied", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun showLanguageDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(24, 16, 24, 8)
        }
        val bEn = RadioButton(this).apply { text = "English"; setTextColor(Color.WHITE); id = 1 }
        val bHi = RadioButton(this).apply { text = "हिन्दी (Hindi)"; setTextColor(Color.WHITE); id = 2 }
        val bAs = RadioButton(this).apply { text = "অসমীয়া (Assamese)"; setTextColor(Color.WHITE); id = 3 }
        group.addView(bEn)
        group.addView(bHi)
        group.addView(bAs)

        AlertDialog.Builder(this)
            .setTitle("🌐 Select Language")
            .setView(group)
            .setPositiveButton("OK") { _, _ ->
                val lang = when (group.checkedRadioButtonId) {
                    2 -> "hi"
                    3 -> "as"
                    else -> "en"
                }
                prefs.edit().putString("app_lang", lang).apply()
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showSocialLinksDialog(prefs: android.content.SharedPreferences) {
        val info = "Facebook: ${prefs.getString("social_fb", "not set")}\n" +
            "WhatsApp: ${prefs.getString("social_wa", "not set")}\n" +
            "Telegram: ${prefs.getString("social_tg", "https://t.me/captain_smart_pro")}\n" +
            "YouTube: ${prefs.getString("social_yt", "not set")}"
        AlertDialog.Builder(this)
            .setTitle("📱 Social Links")
            .setMessage(info)
            .setPositiveButton("CLOSE", null)
            .show()
    }

    private fun showAboutDialog() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val txt = prefs.getString(
            "custom_about_text",
            "Captain Smart Pro — Companion for Every Rider\n\n" +
                "1. Rules & Auto Accept\n" +
                "• Open Settings > Accessibility > Downloaded apps > Captain Smart Pro and turn it ON.\n" +
                "• Set Pickup (Km), Drop (Km), Min Fare (₹), and Parcel mode cleanly while display is ON.\n\n" +
                "2. Battery & GPS Settings\n" +
                "• Keep Phone Location (GPS) ON and set Battery Saver to No Restrictions so background service never stops."
        ) ?: ""
        AlertDialog.Builder(this)
            .setTitle("ℹ About Captain Smart Pro")
            .setMessage(txt)
            .setPositiveButton("CLOSE", null)
            .show()
    }

    private fun buildSocialLinksCard(prefs: android.content.SharedPreferences): View {
        val card = makeGoldCard("#12110C", "#B69121").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        card.addView(TextView(this).apply {
            text = "📱 Social Links"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        })

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }
        val fbStatus = if (prefs.getString("social_fb", "").isNullOrEmpty()) "not set" else "link"
        val waStatus = if (prefs.getString("social_wa", "").isNullOrEmpty()) "not set" else "link"
        row1.addView(makeGoldButton("f  facebook • $fbStatus", "#17140B", "#785E14") {
            openUrlOrToast(prefs.getString("social_fb", ""))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        row1.addView(makeGoldButton("◎  whatsapp • $waStatus", "#17140B", "#785E14") {
            openUrlOrToast(prefs.getString("social_wa", ""))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
        }
        val tgLink = prefs.getString("social_tg", "https://t.me/captain_smart_pro") ?: ""
        val ytStatus = if (prefs.getString("social_yt", "").isNullOrEmpty()) "not set" else "link"
        row2.addView(makeGoldButton("✈  telegram • link", "#17140B", "#785E14") {
            openUrlOrToast(tgLink)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        row2.addView(makeGoldButton("▶  youtube • $ytStatus", "#17140B", "#785E14") {
            openUrlOrToast(prefs.getString("social_yt", ""))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })

        card.addView(row1)
        card.addView(row2)
        return card
    }

    private fun openUrlOrToast(url: String?) {
        if (!url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) { }
        } else {
            Toast.makeText(this, "Link not set", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addChatMessage(sender: String, type: String, body: String) {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "live_chat_messages")
        val obj = JSONObject().apply {
            put("sender", sender)
            put("type", type)
            put("body", body)
            put("ts", System.currentTimeMillis())
        }
        arr.put(obj)
        prefs.edit().putString("live_chat_messages", arr.toString()).apply()
    }

    private fun cleanupFourHourHistory() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val fourHoursMs = 4L * 60L * 60L * 1000L
        val now = System.currentTimeMillis()
        val arr = getJsonArray(prefs, "rider_history_4h")
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (now - obj.optLong("timestamp", now) <= fourHoursMs) {
                kept.put(obj)
            }
        }
        prefs.edit().putString("rider_history_4h", kept.toString()).apply()
    }

    private fun startRecordingInternal() {
        try {
            val f = File(cacheDir, "rec_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION")
            val rec = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(f.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = rec
            recordedAudioFile = f.absolutePath
            isRecording = true
        } catch (_: Exception) {
            isRecording = false
        }
    }

    private fun stopRecordingInternal(): String? {
        val path = recordedAudioFile
        if (isRecording) {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (_: Exception) { }
            mediaRecorder = null
            isRecording = false
        }
        return path
    }

    private fun releasePlayer() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) { }
        mediaPlayer = null
    }

    private fun getJsonArray(prefs: android.content.SharedPreferences, key: String): JSONArray {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun formatCleanAmount(v: Double): String {
        return if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)
    }

    private fun makeGoldCard(bgHex: String, borderHex: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * resources.displayMetrics.density
                setColor(Color.parseColor(bgHex))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor(borderHex))
            }
        }
    }

    private fun makeStatCard(title: String, value: String, sub: String, accentHex: String): LinearLayout {
        val box = makeGoldCard("#12110C", "#B69121").apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        box.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor(accentHex))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = value
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 2)
        })
        box.addView(TextView(this).apply {
            text = sub
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 11f
            gravity = Gravity.CENTER
        })
        return box
    }

    private fun makeSmallRuleBox(initial: String): EditText {
        return EditText(this).apply {
            setText(initial)
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(14, 6, 14, 6)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * resources.displayMetrics.density
                setColor(Color.parseColor("#19150B"))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor("#D4AF37"))
            }
        }
    }

    private fun makeRuleSwitchRow(
        label: String,
        editBox: EditText,
        checked: Boolean,
        onToggle: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 10, 12, 10)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * resources.displayMetrics.density
                setColor(Color.parseColor("#0D0D11"))
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.parseColor("#6B5514"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val stateTag = TextView(this).apply {
            text = if (checked) "ON" else "OFF"
            setTextColor(if (checked) Color.parseColor("#F5C427") else Color.parseColor("#A1A1AA"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(10, 0, 8, 0)
        }
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                stateTag.text = if (isChecked) "ON" else "OFF"
                stateTag.setTextColor(if (isChecked) Color.parseColor("#F5C427") else Color.parseColor("#A1A1AA"))
                onToggle(isChecked)
            }
        }
        row.addView(tv)
        row.addView(editBox)
        row.addView(stateTag)
        row.addView(sw)
        return row
    }

    private fun makeSimpleSwitchRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 10, 12, 10)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * resources.displayMetrics.density
                setColor(Color.parseColor("#0D0D11"))
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.parseColor("#6B5514"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val stateTag = TextView(this).apply {
            text = if (checked) "ON" else "OFF"
            setTextColor(if (checked) Color.parseColor("#F5C427") else Color.parseColor("#A1A1AA"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 8, 0)
        }
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                stateTag.text = if (isChecked) "ON" else "OFF"
                stateTag.setTextColor(if (isChecked) Color.parseColor("#F5C427") else Color.parseColor("#A1A1AA"))
                onToggle(isChecked)
            }
        }
        row.addView(tv)
        row.addView(stateTag)
        row.addView(sw)
        return row
    }

    @SuppressLint("SetTextI18n")
    private fun makeGoldButton(
        text: String,
        bgHex: String,
        borderHex: String,
        onClick: (View) -> Unit
    ): Button {
        return Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(14, 12, 14, 12)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * resources.displayMetrics.density
                setColor(Color.parseColor(bgHex))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor(borderHex))
            }
            setOnClickListener { v -> onClick(v) }
        }
    }
}
