package com.riderspecial.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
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

    private var currentRole = "RIDER" // "RIDER" or "ADMIN"
    private var activeTab = "HOME" // "HOME", "HISTORY", "MESSENGER", "PLAN"
    private var adminOnline = true
    private var adminMuted = false
    private var speakerEnabled = true
    private var inLiveCall = false
    private var callSeconds = 0
    private var isRecordingAudio = false
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var recordedAudioPath: String? = null

    private lateinit var rootContainer: LinearLayout
    private lateinit var contentContainer: LinearLayout
    private var callTimerView: TextView? = null

    private val callTicker = object : Runnable {
        override fun run() {
            if (inLiveCall) {
                callSeconds++
                val mins = callSeconds / 60
                val secs = callSeconds % 60
                callTimerView?.text = String.format(Locale.US, "⏱ %02d:%02d", mins, secs)
                uiHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val historyPeriodicCleaner = object : Runnable {
        override fun run() {
            cleanupFourHourHistory()
            if (currentRole == "RIDER" && activeTab == "HISTORY") {
                renderCurrentScreen()
            }
            uiHandler.postDelayed(this, 60_000L)
        }
    }

    private val historyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (currentRole == "RIDER" && activeTab == "HISTORY") {
                renderCurrentScreen()
            } else if (currentRole == "ADMIN") {
                renderCurrentScreen()
            }
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            sendRiderMediaMessage(type = "PHOTO", uriString = uri.toString(), label = "Photo Attachment")
        }
    }

    private val pickAudioLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            if (currentRole == "ADMIN") {
                broadcastAdminMessage(text = "🎙 Audio Broadcast", audioUri = uri.toString())
            } else {
                sendRiderMediaMessage(type = "AUDIO", uriString = uri.toString(), label = "Audio Recording")
            }
        }
    }

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains("repeat_tap_interval_ms")) {
            prefs.edit().putLong("repeat_tap_interval_ms", 185L).apply()
        }
        if (!prefs.contains("rider_plan_active")) {
            prefs.edit().putBoolean("rider_plan_active", true).apply()
        }

        requestNeededPermissions()
        cleanupFourHourHistory()
        cleanupExpiredMessengerItems()

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 48)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        scrollView.addView(contentContainer)
        rootContainer.addView(scrollView)
        setContentView(rootContainer)

        renderCurrentScreen()
        uiHandler.postDelayed(historyPeriodicCleaner, 60_000L)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(RideAutoAcceptService.ACTION_HISTORY_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(historyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(historyReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(historyReceiver)
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(callTicker)
        uiHandler.removeCallbacks(historyPeriodicCleaner)
        stopAudioRecordingIfActive()
        releaseAudioPlayer()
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
            requestPermissionsLauncher.launch(missing.toTypedArray())
        }
    }

    private fun renderCurrentScreen() {
        cleanupFourHourHistory()
        cleanupExpiredMessengerItems()
        contentContainer.removeAllViews()

        contentContainer.addView(buildTopHeader3D())
        contentContainer.addView(buildRoleSwitcher3D())

        if (inLiveCall) {
            contentContainer.addView(buildLiveCallCard3D())
        }

        if (currentRole == "ADMIN") {
            renderAdminPanel()
        } else {
            contentContainer.addView(buildRiderTabBar3D())
            when (activeTab) {
                "HISTORY" -> renderRiderHistory4h()
                "MESSENGER" -> renderMessengerPanel(isAdmin = false)
                "PLAN" -> renderRiderPlanPanel()
                else -> renderRiderHome()
            }
        }
    }

    private fun buildTopHeader3D(): View {
        val card = make3DCard("#171721", "#D4AF37", radiusDp = 22f)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = "Captain Smart Pro"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            val statusBadge = if (adminOnline) "Admin Online ✓" else "Admin Offline"
            text = "Dibrugarh Fleet • $statusBadge"
            setTextColor(if (adminOnline) Color.parseColor("#4ADE80") else Color.parseColor("#CBD5E1"))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        }

        titleBox.addView(title)
        titleBox.addView(subtitle)

        val callBtn = make3DButton(
            text = if (inLiveCall) "End Call" else "Live Call",
            bgHex = if (inLiveCall) "#991B1B" else "#1E3A8A",
            borderHex = if (inLiveCall) "#F87171" else "#60A5FA"
        ) {
            if (inLiveCall) {
                stopLiveCall()
            } else {
                startLiveCall()
            }
        }

        row.addView(titleBox)
        row.addView(callBtn)
        card.addView(row)
        return card
    }

    private fun buildRoleSwitcher3D(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val riderBtn = make3DButton(
            text = "Rider Panel",
            bgHex = if (currentRole == "RIDER") "#7C2D12" else "#16161D",
            borderHex = if (currentRole == "RIDER") "#FBBF24" else "#334155"
        ) {
            currentRole = "RIDER"
            activeTab = "HOME"
            renderCurrentScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 10
            }
        }

        val adminBtn = make3DButton(
            text = "Admin Panel",
            bgHex = if (currentRole == "ADMIN") "#78350F" else "#16161D",
            borderHex = if (currentRole == "ADMIN") "#FACC15" else "#334155"
        ) {
            currentRole = "ADMIN"
            renderCurrentScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 10
            }
        }

        row.addView(riderBtn)
        row.addView(adminBtn)
        return row
    }

    private fun buildLiveCallCard3D(): View {
        val card = make3DCard("#132620", "#34D399", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val header = TextView(this).apply {
            text = "🔊 Live Voice Call Connected"
            setTextColor(Color.parseColor("#6EE7B7"))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }

        val timer = TextView(this).apply {
            val mins = callSeconds / 60
            val secs = callSeconds % 60
            text = String.format(Locale.US, "⏱ %02d:%02d", mins, secs)
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 8, 0, 12)
        }
        callTimerView = timer

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val speakerBtn = make3DButton(
            text = if (speakerEnabled) "Speaker: ON" else "Speaker: OFF",
            bgHex = "#065F46",
            borderHex = "#34D399"
        ) {
            speakerEnabled = !speakerEnabled
            applyAudioRouting()
            renderCurrentScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 8
            }
        }

        controls.addView(speakerBtn)

        if (currentRole == "ADMIN") {
            val muteBtn = make3DButton(
                text = if (adminMuted) "Unmute" else "Mute",
                bgHex = if (adminMuted) "#7F1D1D" else "#1E293B",
                borderHex = "#FBBF24"
            ) {
                adminMuted = !adminMuted
                applyAudioRouting()
                renderCurrentScreen()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 8
                }
            }
            controls.addView(muteBtn)
        }

        card.addView(header)
        card.addView(timer)
        card.addView(controls)
        return card
    }

    private fun startLiveCall() {
        inLiveCall = true
        callSeconds = 0
        applyAudioRouting()
        uiHandler.removeCallbacks(callTicker)
        uiHandler.postDelayed(callTicker, 1000L)
        renderCurrentScreen()
    }

    private fun stopLiveCall() {
        inLiveCall = false
        callSeconds = 0
        uiHandler.removeCallbacks(callTicker)
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_NORMAL
        audioManager.isMicrophoneMute = false
        renderCurrentScreen()
    }

    private fun applyAudioRouting() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = speakerEnabled
        if (currentRole == "ADMIN") {
            audioManager.isMicrophoneMute = adminMuted
        }
    }

    private fun renderAdminPanel() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val totalRides = prefs.getInt("all_time_rides", 0)
        val allTimeEarning = prefs.getString("all_time_earning_str", "0.00")?.toDoubleOrNull() ?: 0.0
        val todayEarning = prefs.getString("today_earning_str", "0.00")?.toDoubleOrNull() ?: 0.0
        val todayRides = prefs.getInt("today_rides", 0)

        val totalRiders = prefs.getInt("registered_riders_count", maxOf(1, totalRides / 5 + 1))
        val onlineRiders = if (adminOnline) prefs.getInt("online_riders_count", maxOf(1, totalRiders)) else 0
        val offlineRiders = maxOf(0, totalRiders - onlineRiders)

        val adminStatusCard = make3DCard("#1B160C", "#F59E0B", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val statusLabel = TextView(this).apply {
            text = if (adminOnline) "Admin Online ✓" else "Admin Offline"
            setTextColor(if (adminOnline) Color.parseColor("#4ADE80") else Color.parseColor("#F87171"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val onlineSwitch = Switch(this).apply {
            isChecked = adminOnline
            setOnCheckedChangeListener { _, isChecked ->
                adminOnline = isChecked
                prefs.edit().putBoolean("admin_online", isChecked).apply()
                renderCurrentScreen()
            }
        }

        statusRow.addView(statusLabel)
        statusRow.addView(onlineSwitch)
        adminStatusCard.addView(statusRow)
        contentContainer.addView(adminStatusCard)

        // Total / Online / Offline Riders row
        val countsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        countsRow.addView(make3DMetricBox("Total Riders", totalRiders.toString(), "#FACC15", "#191923").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
        })
        countsRow.addView(make3DMetricBox("Online Riders", onlineRiders.toString(), "#4ADE80", "#12211A").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginHorizontal = 4 }
        })
        countsRow.addView(make3DMetricBox("Offline Riders", offlineRiders.toString(), "#CBD5E1", "#1B1B24").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 6 }
        })
        contentContainer.addView(countsRow)

        // All-Time Earning & Today Earning (✓ card)
        val earningRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        earningRow.addView(
            make3DMetricBox(
                title = "All-Time Earning",
                value = "₹${formatMoney(allTimeEarning)}",
                accentHex = "#FBBF24",
                bgHex = "#1E1910",
                subText = "Total Rides: $totalRides"
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 8
                }
            }
        )

        earningRow.addView(
            make3DMetricBox(
                title = "Today Earning ✓",
                value = "₹${formatMoney(todayEarning)}",
                accentHex = "#4ADE80",
                bgHex = "#11241B",
                subText = "Today Collection ($totalRiders Riders • $todayRides Rides)"
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 8
                }
            }
        )

        contentContainer.addView(earningRow)

        // Send Message to All Riders (without "(30m)", with Audio/Voice & Delete for all)
        val broadcastCard = make3DCard("#171722", "#D4AF37", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 16 }
        }

        val broadcastTitle = TextView(this).apply {
            text = "📢 Send Message to All Riders"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        }

        val broadcastSub = TextView(this).apply {
            text = "Visible to all riders (including expired plan) until you delete."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, 4, 0, 10)
        }

        val msgInput = EditText(this).apply {
            hint = "Type message for all riders..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0F0F16"))
            setPadding(16, 14, 16, 14)
        }

        val btnRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }

        val sendBtn = make3DButton("Send Message", "#92400E", "#FBBF24") {
            val txt = msgInput.text.toString().trim()
            if (txt.isNotEmpty() || recordedAudioPath != null) {
                broadcastAdminMessage(
                    text = if (txt.isNotEmpty()) txt else "🎙 Voice Broadcast",
                    audioUri = recordedAudioPath
                )
                msgInput.setText("")
                recordedAudioPath = null
                renderCurrentScreen()
            } else {
                Toast.makeText(this, "Enter message or record audio", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 6
            }
        }

        val recBtn = make3DButton(
            text = if (isRecordingAudio) "Stop Rec" else "Record Audio",
            bgHex = if (isRecordingAudio) "#991B1B" else "#1E293B",
            borderHex = "#38BDF8"
        ) {
            toggleAudioRecording { savedPath ->
                recordedAudioPath = savedPath
                Toast.makeText(this, "Audio ready to send", Toast.LENGTH_SHORT).show()
                renderCurrentScreen()
            }
            renderCurrentScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 6
            }
        }

        btnRow1.addView(sendBtn)
        btnRow1.addView(recBtn)

        val pickAudioBtn = make3DButton("Upload Audio File", "#1E1B4B", "#818CF8") {
            pickAudioLauncher.launch("audio/*")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }

        broadcastCard.addView(broadcastTitle)
        broadcastCard.addView(broadcastSub)
        broadcastCard.addView(msgInput)
        broadcastCard.addView(btnRow1)
        broadcastCard.addView(pickAudioBtn)

        // Active broadcasts list with Delete (removes for all riders)
        val broadcasts = getJsonArray(prefs, "admin_broadcasts")
        for (i in 0 until broadcasts.length()) {
            val item = broadcasts.optJSONObject(i) ?: continue
            val bRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#11111A"))
                setPadding(14, 12, 14, 12)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10 }
            }

            val bText = TextView(this).apply {
                val hasAud = item.optString("audioUri", "").isNotEmpty()
                text = "• ${item.optString("text", "")}${if (hasAud) " [Audio]" else ""}"
                setTextColor(Color.WHITE)
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val delBtn = make3DButton("Delete All", "#7F1D1D", "#F87171") {
                removeAdminBroadcastAt(i)
                renderCurrentScreen()
            }

            bRow.addView(bText)
            bRow.addView(delBtn)
            broadcastCard.addView(bRow)
        }

        contentContainer.addView(broadcastCard)

        // Messenger Inbox (12h retention + Admin delete syncs removal from rider Messenger)
        val messengerHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 18 }
        }
        val mTitle = TextView(this).apply {
            text = "💬 Messenger (12h Sync)"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }
        messengerHeader.addView(mTitle)
        contentContainer.addView(messengerHeader)
        contentContainer.addView(renderMessengerPanel(isAdmin = true))
    }

    private fun buildRiderTabBar3D(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val tabs = listOf(
            "HOME" to "Auto Rules",
            "HISTORY" to "4h History",
            "MESSENGER" to "Messenger ✓",
            "PLAN" to "Plan"
        )

        for ((key, label) in tabs) {
            val selected = activeTab == key
            val btn = make3DButton(
                text = label,
                bgHex = if (selected) "#78350F" else "#161620",
                borderHex = if (selected) "#FACC15" else "#334155"
            ) {
                activeTab = key
                renderCurrentScreen()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 10 }
            }
            row.addView(btn)
        }

        scroll.addView(row)
        return scroll
    }

    private fun renderRiderHome() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)

        // Admin Broadcasts visible to ALL riders (even expired plan)
        val broadcasts = getJsonArray(prefs, "admin_broadcasts")
        if (broadcasts.length() > 0) {
            val bCard = make3DCard("#1A1526", "#A78BFA", radiusDp = 18f).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 14 }
            }
            val bTitle = TextView(this).apply {
                text = "📢 Admin Notice"
                setTextColor(Color.parseColor("#DDD6FE"))
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
            }
            bCard.addView(bTitle)
            for (i in 0 until broadcasts.length()) {
                val obj = broadcasts.optJSONObject(i) ?: continue
                val tv = TextView(this).apply {
                    val aud = obj.optString("audioUri", "")
                    text = "• ${obj.optString("text", "")}${if (aud.isNotEmpty()) " (Tap to Play Audio)" else ""}"
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    setPadding(0, 8, 0, 4)
                    if (aud.isNotEmpty()) {
                        setOnClickListener { playAudioFromString(aud) }
                    }
                }
                bCard.addView(tv)
            }
            contentContainer.addView(bCard)
        }

        val accCard = make3DCard("#171722", "#38BDF8", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val accTitle = TextView(this).apply {
            text = "⚙ Accessibility & Auto-Accept (180ms/190ms)"
            setTextColor(Color.parseColor("#7DD3FC"))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }

        val accBtn = make3DButton("Open Accessibility Settings", "#075985", "#38BDF8") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }

        val autoSwitch = Switch(this).apply {
            text = "AUTO ACCEPT (185ms Fast Retry)"
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("auto_accept_enabled", true)
            setPadding(0, 14, 0, 6)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("auto_accept_enabled", checked).apply()
            }
        }

        accCard.addView(accTitle)
        accCard.addView(accBtn)
        accCard.addView(autoSwitch)
        contentContainer.addView(accCard)

        val rulesCard = make3DCard("#171722", "#D4AF37", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val rulesTitle = TextView(this).apply {
            text = "🎯 Order Filters (>= Amount / <= Distance / Parcel)"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }

        val minFareEnabled = prefs.getBoolean("filter_min_fare_enabled", false)
        val minFareSwitch = Switch(this).apply {
            text = "Min Fare Rule (>=)"
            setTextColor(Color.WHITE)
            isChecked = minFareEnabled
            setPadding(0, 10, 0, 4)
        }
        val minFareInput = makeInput("Min Fare ₹ (e.g. 50)", prefs.getString("min_fare_value", "") ?: "")

        val parcelEnabled = prefs.getBoolean("filter_parcel_enabled", false)
        val parcelSwitch = Switch(this).apply {
            text = "Parcel Mode Rule (>=)"
            setTextColor(Color.WHITE)
            isChecked = parcelEnabled
            setPadding(0, 10, 0, 4)
        }
        val parcelFareInput = makeInput("Parcel Min Fare ₹", prefs.getString("parcel_min_fare_value", "") ?: "")

        val pickupEnabled = prefs.getBoolean("filter_pickup_enabled", false)
        val pickupSwitch = Switch(this).apply {
            text = "Pickup Distance Rule (<= km)"
            setTextColor(Color.WHITE)
            isChecked = pickupEnabled
            setPadding(0, 10, 0, 4)
        }
        val maxPickupInput = makeInput("Max Pickup km", prefs.getString("max_pickup_km", "") ?: "")

        val dropEnabled = prefs.getBoolean("filter_drop_enabled", false)
        val dropSwitch = Switch(this).apply {
            text = "Drop Distance Rule (<= km)"
            setTextColor(Color.WHITE)
            isChecked = dropEnabled
            setPadding(0, 10, 0, 4)
        }
        val maxDropInput = makeInput("Max Drop km", prefs.getString("max_drop_km", "") ?: "")

        val saveBtn = make3DButton("Save Rules", "#92400E", "#FBBF24") {
            prefs.edit()
                .putBoolean("filter_min_fare_enabled", minFareSwitch.isChecked)
                .putString("min_fare_value", minFareInput.text.toString().trim())
                .putBoolean("filter_parcel_enabled", parcelSwitch.isChecked)
                .putString("parcel_min_fare_value", parcelFareInput.text.toString().trim())
                .putBoolean("filter_pickup_enabled", pickupSwitch.isChecked)
                .putString("max_pickup_km", maxPickupInput.text.toString().trim())
                .putBoolean("filter_drop_enabled", dropSwitch.isChecked)
                .putString("max_drop_km", maxDropInput.text.toString().trim())
                .apply()
            Toast.makeText(this, "Rules saved", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        rulesCard.addView(rulesTitle)
        rulesCard.addView(minFareSwitch)
        rulesCard.addView(minFareInput)
        rulesCard.addView(parcelSwitch)
        rulesCard.addView(parcelFareInput)
        rulesCard.addView(pickupSwitch)
        rulesCard.addView(maxPickupInput)
        rulesCard.addView(dropSwitch)
        rulesCard.addView(maxDropInput)
        rulesCard.addView(saveBtn)
        contentContainer.addView(rulesCard)
    }

    private fun renderRiderHistory4h() {
        cleanupFourHourHistory()
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "rider_history_4h")

        val card = make3DCard("#171722", "#FACC15", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val heading = TextView(this).apply {
            text = "🕒 Accepted Ride History (Auto-Clears in 4h)"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        }

        val info = TextView(this).apply {
            text = "Exact amount, pickup, drop & order text shown as received."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setPadding(0, 4, 0, 12)
        }

        card.addView(heading)
        card.addView(info)

        if (arr.length() == 0) {
            val emptyTv = TextView(this).apply {
                text = "No accepted rides in the last 4 hours."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 14f
                setPadding(0, 12, 0, 12)
            }
            card.addView(emptyTv)
        } else {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val amountVal = obj.optDouble("amount", 0.0)
                val pickupVal = obj.optDouble("pickupKm", 0.0)
                val dropVal = obj.optDouble("dropKm", 0.0)
                val rawText = obj.optString("rawText", "")

                val itemBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(Color.parseColor("#101018"))
                    setPadding(16, 14, 16, 14)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 10 }
                }

                val amtTv = TextView(this).apply {
                    text = "Amount: ₹${formatMoney(amountVal)}"
                    setTextColor(Color.parseColor("#4ADE80"))
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                }

                val distTv = TextView(this).apply {
                    text = "Pickup: ${pickupVal} km  |  Drop: ${dropVal} km"
                    setTextColor(Color.parseColor("#F8FAFC"))
                    textSize = 14f
                    setPadding(0, 4, 0, 4)
                }

                val routeTv = TextView(this).apply {
                    text = rawText
                    setTextColor(Color.parseColor("#E2E8F0"))
                    textSize = 13f
                }

                itemBox.addView(amtTv)
                itemBox.addView(distTv)
                itemBox.addView(routeTv)
                card.addView(itemBox)
            }
        }

        contentContainer.addView(card)
    }

    private fun renderMessengerPanel(isAdmin: Boolean): View {
        cleanupExpiredMessengerItems()
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "messenger_items_12h")

        val card = make3DCard("#171722", "#38BDF8", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val title = TextView(this).apply {
            text = "Messenger"
            setTextColor(Color.parseColor("#7DD3FC"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        }

        val speedTv = TextView(this).apply {
            text = "Net Speed: ${currentSpeedLabel()}"
            setTextColor(Color.parseColor("#4ADE80"))
            textSize = 12f
            setPadding(0, 4, 0, 10)
        }

        card.addView(title)
        card.addView(speedTv)

        if (!isAdmin) {
            val input = EditText(this).apply {
                hint = "Write message..."
                setHintTextColor(Color.parseColor("#94A3B8"))
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#0F0F16"))
                setPadding(16, 12, 16, 12)
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10 }
            }

            val sendTextBtn = make3DButton("Send", "#0369A1", "#38BDF8") {
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    addMessengerItem(type = "TEXT", content = txt)
                    input.setText("")
                    renderCurrentScreen()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 6
                }
            }

            val photoBtn = make3DButton("Photo", "#1E293B", "#FACC15") {
                pickPhotoLauncher.launch("image/*")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginHorizontal = 4
                }
            }

            val audioBtn = make3DButton(
                text = if (isRecordingAudio) "Stop" else "Audio",
                bgHex = if (isRecordingAudio) "#991B1B" else "#1E293B",
                borderHex = "#34D399"
            ) {
                toggleAudioRecording { savedPath ->
                    addMessengerItem(type = "AUDIO", content = savedPath)
                    renderCurrentScreen()
                }
                renderCurrentScreen()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 6
                }
            }

            row.addView(sendTextBtn)
            row.addView(photoBtn)
            row.addView(audioBtn)

            card.addView(input)
            card.addView(row)
        }

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val type = item.optString("type", "TEXT")
            val content = item.optString("content", "")
            val speedTag = item.optString("speed", currentSpeedLabel())

            val msgBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#101018"))
                setPadding(14, 12, 14, 12)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 10 }
            }

            when (type) {
                "PHOTO" -> {
                    val info = TextView(this).apply {
                        text = "📷 Photo ($speedTag)"
                        setTextColor(Color.parseColor("#FACC15"))
                        textSize = 13f
                        setTypeface(typeface, Typeface.BOLD)
                    }
                    val imgView = ImageView(this).apply {
                        adjustViewBounds = true
                        maxHeight = 420
                        setPadding(0, 8, 0, 4)
                        try {
                            setImageURI(Uri.parse(content))
                        } catch (_: Exception) { }
                    }
                    msgBox.addView(info)
                    msgBox.addView(imgView)
                }
                "AUDIO" -> {
                    val playBtn = make3DButton("▶ Play Audio ($speedTag)", "#065F46", "#34D399") {
                        playAudioFromString(content)
                    }
                    msgBox.addView(playBtn)
                }
                else -> {
                    val tv = TextView(this).apply {
                        text = content
                        setTextColor(Color.WHITE)
                        textSize = 14f
                    }
                    msgBox.addView(tv)
                }
            }

            if (isAdmin) {
                val delBtn = make3DButton("Delete (Sync Remove)", "#7F1D1D", "#F87171") {
                    deleteMessengerItemAt(i)
                    renderCurrentScreen()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 8 }
                }
                msgBox.addView(delBtn)
            }

            card.addView(msgBox)
        }

        return card
    }

    private fun renderRiderPlanPanel() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val planActive = prefs.getBoolean("rider_plan_active", true)

        val card = make3DCard("#1B160C", "#FACC15", radiusDp = 20f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }

        val title = TextView(this).apply {
            text = if (planActive) "✅ Subscription Plan: Active" else "⚠ Subscription Plan: Expired"
            setTextColor(if (planActive) Color.parseColor("#4ADE80") else Color.parseColor("#F87171"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val desc = TextView(this).apply {
            text = if (planActive) {
                "Your active plan stays preserved across updates and re-login."
            } else {
                "Your plan has expired. Select a subscription plan to continue auto-accept."
            }
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 8, 0, 14)
        }

        val togglePlanBtn = make3DButton(
            text = if (planActive) "View Subscription Plans" else "Activate Plan",
            bgHex = "#92400E",
            borderHex = "#FACC15"
        ) {
            prefs.edit().putBoolean("rider_plan_active", true).apply()
            Toast.makeText(this, "Subscription Plan Ready", Toast.LENGTH_SHORT).show()
            renderCurrentScreen()
        }

        card.addView(title)
        card.addView(desc)
        card.addView(togglePlanBtn)
        contentContainer.addView(card)
    }

    private fun broadcastAdminMessage(text: String, audioUri: String?) {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "admin_broadcasts")
        val obj = JSONObject().apply {
            put("text", text)
            put("audioUri", audioUri ?: "")
            put("timestamp", System.currentTimeMillis())
        }
        val updated = JSONArray().apply {
            put(obj)
            for (i in 0 until arr.length()) {
                put(arr.get(i))
            }
        }
        prefs.edit().putString("admin_broadcasts", updated.toString()).apply()
    }

    private fun removeAdminBroadcastAt(index: Int) {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "admin_broadcasts")
        val updated = JSONArray()
        for (i in 0 until arr.length()) {
            if (i != index) {
                updated.put(arr.get(i))
            }
        }
        prefs.edit().putString("admin_broadcasts", updated.toString()).apply()
    }

    private fun sendRiderMediaMessage(type: String, uriString: String, label: String) {
        val speed = currentSpeedLabel()
        addMessengerItem(type = type, content = uriString, speedTag = speed)
        Toast.makeText(this, "$label ($speed)", Toast.LENGTH_SHORT).show()
        renderCurrentScreen()
    }

    private fun addMessengerItem(type: String, content: String, speedTag: String = currentSpeedLabel()) {
        cleanupExpiredMessengerItems()
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "messenger_items_12h")
        val obj = JSONObject().apply {
            put("type", type)
            put("content", content)
            put("speed", speedTag)
            put("timestamp", System.currentTimeMillis())
        }
        val updated = JSONArray().apply {
            put(obj)
            for (i in 0 until arr.length()) {
                put(arr.get(i))
            }
        }
        prefs.edit().putString("messenger_items_12h", updated.toString()).apply()
    }

    private fun deleteMessengerItemAt(index: Int) {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val arr = getJsonArray(prefs, "messenger_items_12h")
        val updated = JSONArray()
        for (i in 0 until arr.length()) {
            if (i != index) {
                updated.put(arr.get(i))
            }
        }
        prefs.edit().putString("messenger_items_12h", updated.toString()).apply()
    }

    private fun cleanupExpiredMessengerItems() {
        val prefs = getSharedPreferences(RideAutoAcceptService.PREFS_NAME, Context.MODE_PRIVATE)
        val twelveHoursMs = 12L * 60L * 60L * 1000L
        val now = System.currentTimeMillis()
        val arr = getJsonArray(prefs, "messenger_items_12h")
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (now - obj.optLong("timestamp", now) <= twelveHoursMs) {
                kept.put(obj)
            }
        }
        prefs.edit().putString("messenger_items_12h", kept.toString()).apply()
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

    private fun toggleAudioRecording(onSaved: (String) -> Unit) {
        if (!isRecordingAudio) {
            try {
                val outFile = File(cacheDir, "voice_${System.currentTimeMillis()}.m4a")
                @Suppress("DEPRECATION")
                val recorder = MediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(outFile.absolutePath)
                    prepare()
                    start()
                }
                mediaRecorder = recorder
                recordedAudioPath = outFile.absolutePath
                isRecordingAudio = true
            } catch (_: Exception) {
                isRecordingAudio = false
                Toast.makeText(this, "Microphone permission required", Toast.LENGTH_SHORT).show()
            }
        } else {
            val path = stopAudioRecordingIfActive()
            if (!path.isNullOrEmpty()) {
                onSaved(path)
            }
        }
    }

    private fun stopAudioRecordingIfActive(): String? {
        val path = recordedAudioPath
        if (isRecordingAudio) {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (_: Exception) { }
            mediaRecorder = null
            isRecordingAudio = false
        }
        return path
    }

    private fun playAudioFromString(source: String) {
        if (source.isEmpty()) return
        releaseAudioPlayer()
        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (source.startsWith("/")) {
                    setDataSource(source)
                } else {
                    setDataSource(this@MainActivity, Uri.parse(source))
                }
                prepare()
                start()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to play audio", Toast.LENGTH_SHORT).show()
        }
    }

    private fun releaseAudioPlayer() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) { }
        mediaPlayer = null
    }

    private fun currentSpeedLabel(): String {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork ?: return "25 KB/s"
        val caps = cm.getNetworkCapabilities(active) ?: return "25 KB/s"
        val downKbps = caps.linkDownstreamBandwidthKbps
        return if (downKbps >= 1024) {
            String.format(Locale.US, "%.1f MB/s", downKbps / 8192.0)
        } else {
            "${maxOf(15, downKbps / 8)} KB/s"
        }
    }

    private fun getJsonArray(prefs: android.content.SharedPreferences, key: String): JSONArray {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun formatMoney(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    private fun makeInput(hintText: String, initialValue: String): EditText {
        return EditText(this).apply {
            hint = hintText
            setText(initialValue)
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0F0F16"))
            setPadding(16, 12, 16, 12)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
        }
    }

    private fun make3DCard(bgHex: String, borderHex: String, radiusDp: Float): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 18)
            elevation = 10f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusDp * resources.displayMetrics.density
                setColor(Color.parseColor(bgHex))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor(borderHex))
            }
        }
    }

    private fun make3DMetricBox(
        title: String,
        value: String,
        accentHex: String,
        bgHex: String,
        subText: String? = null
    ): LinearLayout {
        val box = make3DCard(bgHex, accentHex, radiusDp = 18f)
        val tView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor(accentHex))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        }
        val vView = TextView(this).apply {
            text = value
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 6, 0, 2)
        }
        box.addView(tView)
        box.addView(vView)
        if (!subText.isNullOrEmpty()) {
            val sView = TextView(this).apply {
                text = subText
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 11f
            }
            box.addView(sView)
        }
        return box
    }

    @SuppressLint("SetTextI18n")
    private fun make3DButton(
        text: String,
        bgHex: String,
        borderHex: String,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            elevation = 8f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * resources.displayMetrics.density
                setColor(Color.parseColor(bgHex))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.parseColor(borderHex))
            }
            setOnClickListener { onClick() }
        }
    }
}
