package com.riderspecial.app

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    companion object {
        private const val PREFS_NAME = "captain_swan_prefs"
        private const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
        private const val MAX_VOICE_MS = 120_000L // 2 minutes
        private const val CHANNEL_ID = "captain_swan_alerts"
    }

    private val db by lazy { FirebaseDatabase.getInstance() }
    private val mainHandler = Handler(Looper.getMainLooper())

    private var isAdminMode: Boolean = false
    private var riderName: String = "Rahul Roy"
    private var riderMobile: String = "9954012345"
    private var vehicleType: String = "Bike"
    private var validityDaysLeft: Int = 5
    private var isFreeTrial: Boolean = true
    private var subscriptionApproved: Boolean = false

    private var todayAcceptedRides: Int = 0
    private var todayEarning: Int = 0
    private var totalRidesAllTime: Int = 4807
    private var totalEarningAllTime: Int = 0

    private var autoAcceptOn: Boolean = false
    private var openRideModeOn: Boolean = false
    private var pickupFilterOn: Boolean = false
    private var maxPickupKm: Double = 1.0
    private var dropFilterOn: Boolean = false
    private var maxDropKm: Double = 4.0
    private var minFareFilterOn: Boolean = true
    private var minFareAmount: Int = 100

    private var referEnabled: Boolean = true
    private var referrerBonusDays: Int = 5
    private var newRiderBonusDays: Int = 5

    // Live audio recording state (max 2 minutes)
    private var mediaRecorder: MediaRecorder? = null
    private var recordedAudioFile: File? = null
    private var isRecordingVoice: Boolean = false
    private var recordStartMs: Long = 0L
    private var recordTimerTextView: TextView? = null

    // Live call state
    private var isCallConnected: Boolean = false
    private var isCallMuted: Boolean = false
    private var isLoudspeakerOn: Boolean = true
    private var callStartMs: Long = 0L
    private var callTimerTextView: TextView? = null
    private var ringtoneMediaPlayer: MediaPlayer? = null
    private var audioRecordStream: AudioRecord? = null
    private var isStreamingLiveVoice: Boolean = false

    // Media picker target ("rider_photo", "admin_photo", "admin_audio")
    private var pendingMediaTarget: String = ""

    // Dynamic UI references for live updates
    private lateinit var rootContainer: FrameLayout
    private var validityBadgeView: TextView? = null
    private var todayRidesBoxValue: TextView? = null
    private var todayEarningBoxValue: TextView? = null
    private var adminTodayEarningText: TextView? = null
    private var adminTotalEarningText: TextView? = null
    private var adminTotalRidesText: TextView? = null
    private var adminAudioAlertBanner: TextView? = null
    private var adminPaymentAlertBanner: TextView? = null

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        when (pendingMediaTarget) {
            "rider_photo" -> sendRiderHdPhoto(uri)
            "admin_photo" -> sendAdminHdPhoto(uri)
        }
    }

    private val pickAudioLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        if (pendingMediaTarget == "admin_audio") {
            sendAdminAudioFile(uri)
        }
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (isRecordingVoice) {
                val elapsed = now - recordStartMs
                if (elapsed >= MAX_VOICE_MS) {
                    stopVoiceRecording(autoFinish = true)
                } else {
                    val sec = elapsed / 1000L
                    recordTimerTextView?.text = String.format(
                        Locale.getDefault(),
                        "%02d:%02d / 02:00",
                        sec / 60L,
                        sec % 60L
                    )
                }
            }
            if (isCallConnected && callStartMs > 0L) {
                val sec = (now - callStartMs) / 1000L
                callTimerTextView?.text = String.format(
                    Locale.getDefault(),
                    "%02d:%02d",
                    sec / 60L,
                    sec % 60L
                )
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        requestEssentialPermissions()
        loadLocalState()

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B0A08"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        setContentView(rootContainer)

        attachRealtimeSync()
        renderCurrentScreen()
        mainHandler.post(timerRunnable)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Captain SWAN pro Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun requestEssentialPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.READ_MEDIA_IMAGES)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
        }
    }

    private fun loadLocalState() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        riderName = prefs.getString("rider_name", "Rahul Roy") ?: "Rahul Roy"
        riderMobile = prefs.getString("rider_mobile", "9954012345") ?: "9954012345"
        vehicleType = prefs.getString("vehicle_type", "Bike") ?: "Bike"
        validityDaysLeft = prefs.getInt("validity_days_left", 5)
        isFreeTrial = prefs.getBoolean("is_free_trial", true)
        subscriptionApproved = prefs.getBoolean("subscription_approved", false)

        todayAcceptedRides = prefs.getInt("today_accepted_rides", 0)
        todayEarning = prefs.getInt("today_earning", 0)
        totalRidesAllTime = prefs.getInt("total_rides_all_time", 4807)
        totalEarningAllTime = prefs.getInt("total_earning_all_time", 0)

        autoAcceptOn = prefs.getBoolean("auto_accept_enabled", false)
        openRideModeOn = prefs.getBoolean("open_ride_mode", false)
        pickupFilterOn = prefs.getBoolean("pickup_filter_on", false)
        maxPickupKm = prefs.getFloat("max_pickup_km", 1.0f).toDouble()
        dropFilterOn = prefs.getBoolean("drop_filter_on", false)
        maxDropKm = prefs.getFloat("max_drop_km", 4.0f).toDouble()
        minFareFilterOn = prefs.getBoolean("min_fare_filter_on", true)
        minFareAmount = prefs.getInt("min_fare_amount", 100)

        referEnabled = prefs.getBoolean("refer_enabled", true)
        referrerBonusDays = prefs.getInt("referrer_bonus_days", 5)
        newRiderBonusDays = prefs.getInt("new_rider_bonus_days", 5)
    }

    private fun saveLocalState() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().apply {
            putString("rider_name", riderName)
            putString("rider_mobile", riderMobile)
            putString("vehicle_type", vehicleType)
            putInt("validity_days_left", validityDaysLeft)
            putBoolean("is_free_trial", isFreeTrial)
            putBoolean("subscription_approved", subscriptionApproved)
            putInt("today_accepted_rides", todayAcceptedRides)
            putInt("today_earning", todayEarning)
            putInt("total_rides_all_time", totalRidesAllTime)
            putInt("total_earning_all_time", totalEarningAllTime)
            putBoolean("auto_accept_enabled", autoAcceptOn)
            putBoolean("open_ride_mode", openRideModeOn)
            putBoolean("pickup_filter_on", pickupFilterOn)
            putFloat("max_pickup_km", maxPickupKm.toFloat())
            putBoolean("drop_filter_on", dropFilterOn)
            putFloat("max_drop_km", maxDropKm.toFloat())
            putBoolean("min_fare_filter_on", minFareFilterOn)
            putInt("min_fare_amount", minFareAmount)
            putBoolean("refer_enabled", referEnabled)
            putInt("referrer_bonus_days", referrerBonusDays)
            putInt("new_rider_bonus_days", newRiderBonusDays)
            apply()
        }
    }

    private fun attachRealtimeSync() {
        // Sync locked subscription/plan config from admin without overwriting when user saves
        db.reference.child("config").child("refer_settings")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!snapshot.exists()) return
                    referEnabled = snapshot.child("enabled").getValue(Boolean::class.java) ?: referEnabled
                    referrerBonusDays = snapshot.child("referrerBonusDays").getValue(Int::class.java) ?: referrerBonusDays
                    newRiderBonusDays = snapshot.child("newRiderBonusDays").getValue(Int::class.java) ?: newRiderBonusDays
                    saveLocalState()
                }

                override fun onCancelled(error: DatabaseError) {}
            })

        // Sync rider subscription/trial validity & instant approval
        if (riderMobile.isNotBlank()) {
            db.reference.child("riders").child(riderMobile)
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (!snapshot.exists()) return
                        val days = snapshot.child("validityDays").getValue(Int::class.java)
                        if (days != null) {
                            validityDaysLeft = days
                        }
                        val trialFlag = snapshot.child("isFreeTrial").getValue(Boolean::class.java)
                        if (trialFlag != null) {
                            isFreeTrial = trialFlag
                        }
                        val approvedNow = snapshot.child("approved").getValue(Boolean::class.java) ?: false
                        if (approvedNow && !subscriptionApproved) {
                            subscriptionApproved = true
                            saveLocalState()
                            Toast.makeText(
                                this@MainActivity,
                                "Subscription Approved! Validity: $validityDaysLeft Days",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        refreshValidityBadge()
                        saveLocalState()
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            // Sync 12-hour ride history for today's accepted rides & today's earning
            val now = System.currentTimeMillis()
            db.reference.child("ride_history_12h").child(riderMobile)
                .orderByChild("expiresAt")
                .startAt(now.toDouble())
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        var count = 0
                        var sum = 0
                        for (child in snapshot.children) {
                            val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                            if (exp > System.currentTimeMillis()) {
                                count++
                                sum += (child.child("amount").getValue(Int::class.java) ?: 0)
                            } else {
                                child.ref.removeValue()
                            }
                        }
                        todayAcceptedRides = count
                        todayEarning = sum
                        saveLocalState()
                        refreshRiderMetrics()
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })

            // Listen for incoming live calls to rider
            db.reference.child("live_calls").child(riderMobile)
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val status = snapshot.child("status").getValue(String::class.java) ?: ""
                        val caller = snapshot.child("caller").getValue(String::class.java) ?: "Admin"
                        if (status == "RINGING" && !isAdminMode) {
                            showIncomingCallDialog(caller, riderMobile)
                        } else if (status == "ENDED") {
                            stopLiveCallAudioAndTimers()
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })
        }

        // Admin listeners for rider messages/audios/photos & payment requests
        db.reference.child("admin_inbox").limitToLast(20)
            .addChildEventListener(object : ChildEventListener {
                override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                    val sender = snapshot.child("riderName").getValue(String::class.java) ?: "Rider"
                    val mobile = snapshot.child("riderMobile").getValue(String::class.java) ?: ""
                    val type = snapshot.child("type").getValue(String::class.java) ?: "MESSAGE"
                    val text = snapshot.child("text").getValue(String::class.java) ?: ""
                    val photoBase64 = snapshot.child("photoBase64").getValue(String::class.java)
                    val audioBase64 = snapshot.child("audioBase64").getValue(String::class.java)

                    if (isAdminMode) {
                        adminAudioAlertBanner?.text = "Rider Alert: $sender ($mobile) - $type"
                        showPushAlert(
                            title = "Captain SWAN pro • $type",
                            body = "$sender ($mobile): ${text.ifBlank { "Tap to view/listen" }}"
                        )
                    }
                    if (isAdminMode && snapshot.key != null) {
                        adminAudioAlertBanner?.setOnClickListener {
                            openRiderSubmissionDialog(sender, mobile, type, text, photoBase64, audioBase64)
                        }
                    }
                }

                override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onChildRemoved(snapshot: DataSnapshot) {}
                override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                override fun onCancelled(error: DatabaseError) {}
            })

        db.reference.child("payment_requests").orderByChild("status").equalTo("PENDING").limitToLast(20)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val pendingCount = snapshot.childrenCount.toInt()
                    if (pendingCount > 0) {
                        adminPaymentAlertBanner?.text = "Payment Requests: $pendingCount Pending (Tap to Approve/Cancel)"
                        val first = snapshot.children.firstOrNull()
                        if (first != null && isAdminMode) {
                            val reqId = first.key ?: ""
                            val rName = first.child("riderName").getValue(String::class.java) ?: "Rider"
                            val rMobile = first.child("riderMobile").getValue(String::class.java) ?: ""
                            val amount = first.child("amount").getValue(Int::class.java) ?: 0
                            val days = first.child("planDays").getValue(Int::class.java) ?: 30
                            adminPaymentAlertBanner?.setOnClickListener {
                                showPaymentRequestActionDialog(reqId, rName, rMobile, amount, days)
                            }
                        }
                    } else {
                        adminPaymentAlertBanner?.text = "Payment Alerts: No pending payment requests"
                    }
                }

                override fun onCancelled(error: DatabaseError) {}
            })

        // Admin earnings & rides summary
        db.reference.child("stats")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    totalRidesAllTime = snapshot.child("totalRides").getValue(Int::class.java) ?: totalRidesAllTime
                    totalEarningAllTime = snapshot.child("totalEarning").getValue(Int::class.java) ?: totalEarningAllTime
                    val adminToday = snapshot.child("todayEarning").getValue(Int::class.java) ?: todayEarning
                    saveLocalState()
                    adminTotalRidesText?.text = "$totalRidesAllTime"
                    adminTotalEarningText?.text = "₹$totalEarningAllTime"
                    adminTodayEarningText?.text = "Today Earning: ₹$adminToday"
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun showPushAlert(title: String, body: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify((System.currentTimeMillis() % 100000).toInt(), notif)
    }

    private fun refreshValidityBadge() {
        val label = if (isFreeTrial) {
            "Trial: ${validityDaysLeft}d Left"
        } else {
            "Valid: ${validityDaysLeft}d Left"
        }
        validityBadgeView?.text = label
    }

    private fun refreshRiderMetrics() {
        todayRidesBoxValue?.text = "$todayAcceptedRides"
        todayEarningBoxValue?.text = "₹$todayEarning"
    }

    private fun renderCurrentScreen() {
        rootContainer.removeAllViews()
        if (isAdminMode) {
            renderAdminPanel()
        } else {
            renderRiderPanel()
        }
    }

    // =========================================================================
    // RIDER PANEL (4H History removed from home; 12H History in top-right 3-dot)
    // =========================================================================
    private fun renderRiderPanel() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0A08"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(28))
        }

        // Top Header Bar
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val adminBtn = makeGoldButton("ADMIN", "#C99A2E", "#120E06").apply {
            setOnClickListener {
                isAdminMode = true
                renderCurrentScreen()
            }
        }

        val logoView = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply {
                leftMargin = dp(8)
                rightMargin = dp(8)
            }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Captain SWAN pro"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        })
        titleCol.addView(TextView(this).apply {
            text = "$riderName • $riderMobile • $vehicleType"
            setTextColor(Color.parseColor("#D4C8A8"))
            textSize = 12f
        })

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val threeDotBtn = makeDarkCardButton("⋮").apply {
            setOnClickListener { view -> showRiderThreeDotMenu(view) }
        }
        val daysBadge = TextView(this).apply {
            text = if (isFreeTrial) "Trial: ${validityDaysLeft}d" else "Valid: ${validityDaysLeft}d"
            setTextColor(Color.parseColor("#FDE047"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(6), dp(3), dp(6), dp(3))
            background = goldBorderDrawable(radiusDp = 6, fillColor = "#1F190B")
        }
        validityBadgeView = daysBadge

        rightCol.addView(threeDotBtn)
        rightCol.addView(daysBadge.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        })

        topRow.addView(adminBtn)
        topRow.addView(logoView)
        topRow.addView(titleCol)
        topRow.addView(rightCol)
        mainCol.addView(topRow)

        // Box 2 & Box 3: Today Accept Ride & Today Earning
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val todayRidesVal = TextView(this).apply {
            text = "$todayAcceptedRides"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        todayRidesBoxValue = todayRidesVal

        val todayEarnVal = TextView(this).apply {
            text = "₹$todayEarning"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        todayEarningBoxValue = todayEarnVal

        statsRow.addView(makeMetricCard("2. Today Accept Ride", todayRidesVal).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            }
        })
        statsRow.addView(makeMetricCard("3. Today Earning", todayEarnVal).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(6)
            }
        })
        mainCol.addView(statsRow)

        // Utility row: Downloaded Apps & Display Over Apps (4H HISTORY button removed)
        val utilityRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        utilityRow.addView(makeDarkCardButton("DOWNLOADED APPS").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(6) }
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS))
            }
        })
        utilityRow.addView(makeDarkCardButton("DISPLAY OVER APPS").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) }
            setOnClickListener {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        })
        mainCol.addView(utilityRow)

        // Rider Help, HD Photo, 2-Min Live Voice Recording & Payment Request
        val helpCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = goldBorderDrawable(radiusDp = 12, fillColor = "#14110B")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        helpCard.addView(TextView(this).apply {
            text = "Rider Support • HD Photo • 2-Min Live Voice • Payment Request"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        })

        val actionBtnsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        actionBtnsRow.addView(makeDarkCardButton("📷 HD Photo").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) }
            setOnClickListener {
                pendingMediaTarget = "rider_photo"
                pickImageLauncher.launch("image/*")
            }
        })
        actionBtnsRow.addView(makeDarkCardButton("🎙 2m Voice").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
            setOnClickListener { openTwoMinuteVoiceRecorderDialog() }
        })
        actionBtnsRow.addView(makeDarkCardButton("💳 Pay Req").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(4) }
            setOnClickListener { openPaymentRequestDialog() }
        })
        helpCard.addView(actionBtnsRow)

        val callAdminBtn = makeGoldButton("📞 Live Call Admin", "#EAB308", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(8) }
            setOnClickListener { startCallToAdmin() }
        }
        helpCard.addView(callAdminBtn)
        mainCol.addView(helpCard)

        // Refer & Earn 3D Trigger Card
        val referCard = makeDarkCardButton("🎁 3D REFER & EARN (Code: $riderMobile)").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply { topMargin = dp(12) }
            setOnClickListener { show3DReferAndEarnDialog() }
        }
        mainCol.addView(referCard)

        // Ride Rules & Filters
        val rulesCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = goldBorderDrawable(radiusDp = 12, fillColor = "#14110B")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        rulesCard.addView(TextView(this).apply {
            text = "Rider Ride Rules (On/Off Per Filter)"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        })

        val autoSwitch = Switch(this).apply {
            text = "⚡ Auto Accept Engine"
            setTextColor(Color.WHITE)
            isChecked = autoAcceptOn
            setOnCheckedChangeListener { _, checked ->
                autoAcceptOn = checked
                saveLocalState()
                syncRiderRulesToFirebase()
            }
        }
        val openModeSwitch = Switch(this).apply {
            text = "⚡ Open Ride Mode (Ignore Filters)"
            setTextColor(Color.parseColor("#FDE047"))
            isChecked = openRideModeOn
            setOnCheckedChangeListener { _, checked ->
                openRideModeOn = checked
                saveLocalState()
                syncRiderRulesToFirebase()
            }
        }
        rulesCard.addView(autoSwitch)
        rulesCard.addView(openModeSwitch)

        rulesCard.addView(makeFilterRow("Pickup (Km)", maxPickupKm.toString(), pickupFilterOn) { valNum, on ->
            maxPickupKm = valNum.toDoubleOrNull() ?: maxPickupKm
            pickupFilterOn = on
            saveLocalState()
            syncRiderRulesToFirebase()
        })
        rulesCard.addView(makeFilterRow("Drop / Trip (Km)", maxDropKm.toString(), dropFilterOn) { valNum, on ->
            maxDropKm = valNum.toDoubleOrNull() ?: maxDropKm
            dropFilterOn = on
            saveLocalState()
            syncRiderRulesToFirebase()
        })
        rulesCard.addView(makeFilterRow("Min Fare (₹)", minFareAmount.toString(), minFareFilterOn) { valNum, on ->
            minFareAmount = valNum.toIntOrNull() ?: minFareAmount
            minFareFilterOn = on
            saveLocalState()
            syncRiderRulesToFirebase()
        })

        mainCol.addView(rulesCard)
        scroll.addView(mainCol)
        rootContainer.addView(scroll)
    }

    private fun showRiderThreeDotMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        // Crossed "All Riders Message" removed; 12-Hour History added here
        popup.menu.add(0, 1, 0, "🕒 History (12h Valid)")
        popup.menu.add(0, 2, 1, "🎁 3D Refer & Earn")
        popup.menu.add(0, 3, 2, "📞 Live Call Admin")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> open12HourRideHistoryDialog()
                2 -> show3DReferAndEarnDialog()
                3 -> startCallToAdmin()
            }
            true
        }
        popup.show()
    }

    private fun open12HourRideHistoryDialog() {
        val now = System.currentTimeMillis()
        val ref = db.reference.child("ride_history_12h").child(riderMobile)

        ref.orderByChild("expiresAt").startAt(now.toDouble())
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val items = mutableListOf<String>()
                    val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
                    var index = 1

                    for (child in snapshot.children) {
                        val exp = child.child("expiresAt").getValue(Long::class.java) ?: 0L
                        if (exp <= System.currentTimeMillis()) {
                            child.ref.removeValue()
                            continue
                        }
                        val amount = child.child("amount").getValue(Int::class.java) ?: 0
                        val pickupKm = child.child("pickupKm").getValue(Double::class.java) ?: 0.0
                        val dropKm = child.child("dropKm").getValue(Double::class.java) ?: 0.0
                        val route = child.child("route").getValue(String::class.java) ?: "Pickup -> Drop"
                        val acceptedAt = child.child("acceptedAt").getValue(Long::class.java) ?: now

                        items.add(
                            "Ride #$index (${timeFmt.format(Date(acceptedAt))})\n" +
                                "• Amount: ₹$amount\n" +
                                "• Pickup Km: ${pickupKm} km | Drop Km: ${dropKm} km\n" +
                                "• Route (From -> To): $route"
                        )
                        index++
                    }

                    val bodyText = if (items.isEmpty()) {
                        "पिछले 12 घंटों में कोई एक्सेप्टेड राइड हिस्ट्री मौजूद नहीं है (12 घंटे बाद हिस्ट्री अपने आप हट जाती है)।"
                    } else {
                        items.joinToString("\n\n--------------------------------\n\n")
                    }

                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("🕒 12-Hour Ride History (Auto-Deletes After 12h)")
                        .setMessage(bodyText)
                        .setPositiveButton("Close", null)
                        .show()
                }

                override fun onCancelled(error: DatabaseError) {
                    Toast.makeText(this@MainActivity, "History load error: ${error.message}", Toast.LENGTH_SHORT).show()
                }
            })
    }

    private fun show3DReferAndEarnDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(Color.parseColor("#141008"))
        }

        box.addView(TextView(this).apply {
            text = "🎁 3D REFER & EARN"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = goldBorderDrawable(radiusDp = 14, fillColor = "#251C09")
        })

        box.addView(TextView(this).apply {
            text = "Your Referral Code (Mobile): $riderMobile\n" +
                "Referrer Bonus: +$referrerBonusDays Days • New Rider Bonus: +$newRiderBonusDays Days\n" +
                "Active Validity Remaining: ${validityDaysLeft} Days"
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        })

        val codeInput = EditText(this).apply {
            hint = "Enter Referrer Mobile Code"
            setHintTextColor(Color.parseColor("#9A8F73"))
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_PHONE
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#0D0B07")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        box.addView(codeInput)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        btnRow.addView(makeGoldButton("Copy Code", "#C99A2E", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(6) }
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Referral Code", riderMobile))
                Toast.makeText(this@MainActivity, "Copied: $riderMobile", Toast.LENGTH_SHORT).show()
            }
        })
        btnRow.addView(makeGoldButton("Apply Code", "#FACC15", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(6) }
            setOnClickListener {
                val refCode = codeInput.text.toString().trim()
                applyReferralBonus(refCode)
            }
        })
        box.addView(btnRow)

        AlertDialog.Builder(this)
            .setView(box)
            .setNegativeButton("Close", null)
            .show()
    }

    private fun applyReferralBonus(referrerMobile: String) {
        if (!referEnabled) {
            Toast.makeText(this, "Refer & Earn is currently off by Admin", Toast.LENGTH_SHORT).show()
            return
        }
        if (referrerMobile.isBlank() || referrerMobile == riderMobile) {
            Toast.makeText(this, "Valid referrer mobile code enter karein", Toast.LENGTH_SHORT).show()
            return
        }

        val myRef = db.reference.child("riders").child(riderMobile)
        myRef.child("referredBy").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.exists() && !snapshot.value.toString().isBlank()) {
                    Toast.makeText(this@MainActivity, "Referral bonus already claimed", Toast.LENGTH_SHORT).show()
                    return
                }
                myRef.child("referredBy").setValue(referrerMobile)
                myRef.child("validityDays").runTransaction(object : Transaction.Handler {
                    override fun doTransaction(currentData: MutableData): Transaction.Result {
                        val cur = currentData.getValue(Int::class.java) ?: validityDaysLeft
                        currentData.value = cur + newRiderBonusDays
                        return Transaction.Result.success(currentData)
                    }

                    override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {
                        if (committed) {
                            validityDaysLeft = currentData?.getValue(Int::class.java) ?: (validityDaysLeft + newRiderBonusDays)
                            saveLocalState()
                            refreshValidityBadge()
                        }
                    }
                })

                db.reference.child("riders").child(referrerMobile).child("validityDays")
                    .runTransaction(object : Transaction.Handler {
                        override fun doTransaction(currentData: MutableData): Transaction.Result {
                            val cur = currentData.getValue(Int::class.java) ?: 0
                            currentData.value = cur + referrerBonusDays
                            return Transaction.Result.success(currentData)
                        }

                        override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {}
                    })

                Toast.makeText(
                    this@MainActivity,
                    "Bonus Added! +$newRiderBonusDays Days for you & +$referrerBonusDays Days for $referrerMobile",
                    Toast.LENGTH_LONG
                ).show()
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun openTwoMinuteVoiceRecorderDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(Color.parseColor("#141008"))
        }

        val timerTv = TextView(this).apply {
            text = "00:00 / 02:00"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        recordTimerTextView = timerTv
        box.addView(timerTv)

        val problemInput = EditText(this).apply {
            hint = "Problem note (optional, e.g. order accept issue)..."
            setHintTextColor(Color.parseColor("#9A8F73"))
            setTextColor(Color.WHITE)
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#0D0B07")
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        box.addView(problemInput)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        val startBtn = makeGoldButton("Start", "#16A34A", "#FFFFFF").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(4) }
        }
        val stopBtn = makeDarkCardButton("Stop").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
        }
        val sendBtn = makeGoldButton("Send", "#FACC15", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                leftMargin = dp(4)
                rightMargin = dp(4)
            }
        }
        val rejectBtn = makeDarkCardButton("Reject").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(4) }
        }

        startBtn.setOnClickListener { startVoiceRecording() }
        stopBtn.setOnClickListener { stopVoiceRecording(autoFinish = false) }
        sendBtn.setOnClickListener {
            if (isRecordingVoice) stopVoiceRecording(autoFinish = false)
            sendRecordedAudioToAdmin(problemInput.text.toString().trim())
        }
        rejectBtn.setOnClickListener {
            rejectRecordedAudio()
            Toast.makeText(this, "Voice recording rejected", Toast.LENGTH_SHORT).show()
        }

        row.addView(startBtn)
        row.addView(stopBtn)
        row.addView(sendBtn)
        row.addView(rejectBtn)
        box.addView(row)

        AlertDialog.Builder(this)
            .setTitle("🎙 Live Audio Recording (Max 2 Min)")
            .setView(box)
            .setNegativeButton("Close") { _, _ -> rejectRecordedAudio() }
            .show()
    }

    private fun startVoiceRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Microphone permission required", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            rejectRecordedAudio()
            val outFile = File(cacheDir, "rider_voice_${System.currentTimeMillis()}.m4a")
            recordedAudioFile = outFile
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            isRecordingVoice = true
            recordStartMs = System.currentTimeMillis()
            Toast.makeText(this, "Recording started (max 2 min)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Record error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopVoiceRecording(autoFinish: Boolean) {
        if (!isRecordingVoice) return
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (_: Exception) {
        } finally {
            mediaRecorder = null
            isRecordingVoice = false
        }
        if (autoFinish) {
            Toast.makeText(this, "2-minute limit reached. Tap Send or Reject.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rejectRecordedAudio() {
        stopVoiceRecording(autoFinish = false)
        recordedAudioFile?.delete()
        recordedAudioFile = null
        recordTimerTextView?.text = "00:00 / 02:00"
    }

    private fun sendRecordedAudioToAdmin(note: String) {
        val file = recordedAudioFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, "Pehle audio record karein", Toast.LENGTH_SHORT).show()
            return
        }
        val bytes = file.readBytes()
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val now = System.currentTimeMillis()

        val payload = mapOf(
            "riderName" to riderName,
            "riderMobile" to riderMobile,
            "type" to "VOICE_2MIN",
            "text" to note,
            "audioBase64" to encoded,
            "createdAt" to now,
            "expiresAt" to (now + TWELVE_HOURS_MS)
        )
        db.reference.child("admin_inbox").push().setValue(payload)
        rejectRecordedAudio()
        Toast.makeText(this, "2-min voice sent to Admin", Toast.LENGTH_SHORT).show()
    }

    private fun openPaymentRequestDialog() {
        val input = EditText(this).apply {
            hint = "Plan days (e.g. 30) or amount note"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9A8F73"))
        }
        AlertDialog.Builder(this)
            .setTitle("💳 Send Payment Request to Admin")
            .setView(input)
            .setPositiveButton("Send Request") { _, _ ->
                val days = input.text.toString().toIntOrNull() ?: 30
                val now = System.currentTimeMillis()
                val req = mapOf(
                    "riderName" to riderName,
                    "riderMobile" to riderMobile,
                    "planDays" to days,
                    "amount" to (days * 10),
                    "status" to "PENDING",
                    "createdAt" to now,
                    "expiresAt" to (now + TWELVE_HOURS_MS)
                )
                db.reference.child("payment_requests").push().setValue(req)
                Toast.makeText(this, "Payment request sent", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sendRiderHdPhoto(uri: Uri) {
        try {
            val stream = contentResolver.openInputStream(uri) ?: return
            val bytes = stream.readBytes()
            stream.close()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val now = System.currentTimeMillis()
            db.reference.child("admin_inbox").push().setValue(
                mapOf(
                    "riderName" to riderName,
                    "riderMobile" to riderMobile,
                    "type" to "HD_PHOTO",
                    "text" to "Full HD Photo from Rider",
                    "photoBase64" to encoded,
                    "createdAt" to now,
                    "expiresAt" to (now + TWELVE_HOURS_MS)
                )
            )
            Toast.makeText(this, "Full HD photo sent to Admin", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Photo send failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // =========================================================================
    // ADMIN PANEL
    // =========================================================================
    private fun renderAdminPanel() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0A08"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(28))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(makeGoldButton("RIDER VIEW", "#C99A2E", "#120E06").apply {
            setOnClickListener {
                isAdminMode = false
                renderCurrentScreen()
            }
        })
        header.addView(TextView(this).apply {
            text = "Captain SWAN pro • Admin Panel"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(10)
            }
        })
        col.addView(header)

        // Alert banners for Rider Audio/Message/Photo & Payment Requests
        val audioBanner = TextView(this).apply {
            text = "Rider Audio & Message Alerts: None"
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 13f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#17130A")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        adminAudioAlertBanner = audioBanner
        col.addView(audioBanner)

        val payBanner = TextView(this).apply {
            text = "Payment Alerts: No pending payment requests"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 13f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#17130A")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        adminPaymentAlertBanner = payBanner
        col.addView(payBanner)

        // Box 4: Today Earning & Total Earning & Total Rides
        val earnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        val totalEarnTv = TextView(this).apply {
            text = "₹$totalEarningAllTime"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        adminTotalEarningText = totalEarnTv

        val totalRidesTv = TextView(this).apply {
            text = "$totalRidesAllTime"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        adminTotalRidesText = totalRidesTv

        earnRow.addView(makeMetricCard("Total Earning (All-Time)", totalEarnTv).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            }
        })
        earnRow.addView(makeMetricCard("4. Today & Total Rides", totalRidesTv).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(6)
            }
        })
        col.addView(earnRow)

        val todayEarnBanner = TextView(this).apply {
            text = "Today Earning: ₹$todayEarning"
            setTextColor(Color.parseColor("#FDE047"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#1F180A")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        adminTodayEarningText = todayEarnBanner
        col.addView(todayEarnBanner)

        // Admin management buttons: Riders & Validity, Refer Bonus Days, Direct Rider Media & Call
        val adminToolsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        adminToolsRow1.addView(makeDarkCardButton("👥 Riders & Validity").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(6) }
            setOnClickListener { openRidersValidityDialog() }
        })
        adminToolsRow1.addView(makeDarkCardButton("🎁 Refer Bonus Days").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) }
            setOnClickListener { openAdminReferSettingsDialog() }
        })
        col.addView(adminToolsRow1)

        val adminToolsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        adminToolsRow2.addView(makeDarkCardButton("📎 Send HD Photo / Audio").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(6) }
            setOnClickListener { openAdminSendMediaToRiderDialog() }
        })
        adminToolsRow2.addView(makeGoldButton("📞 Call Rider", "#EAB308", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) }
            setOnClickListener { startCallToRider(riderMobile) }
        })
        col.addView(adminToolsRow2)

        // Preserved Home Box: Send Message to All Riders
        val broadcastCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = goldBorderDrawable(radiusDp = 12, fillColor = "#14110B")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        broadcastCard.addView(TextView(this).apply {
            text = "📢 Send Message to All Riders"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        })
        val msgBox = EditText(this).apply {
            hint = "Type your message here..."
            setHintTextColor(Color.parseColor("#9A8F73"))
            setTextColor(Color.WHITE)
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#0D0B07")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        broadcastCard.addView(msgBox)
        broadcastCard.addView(makeGoldButton("Send Message", "#C99A2E", "#120E06").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(8) }
            setOnClickListener {
                val txt = msgBox.text.toString().trim()
                if (txt.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    db.reference.child("broadcast_messages").push().setValue(
                        mapOf(
                            "message" to txt,
                            "sentAt" to now,
                            "expiresAt" to (now + TWELVE_HOURS_MS)
                        )
                    )
                    msgBox.text.clear()
                    Toast.makeText(this@MainActivity, "Broadcast sent to all riders", Toast.LENGTH_SHORT).show()
                }
            }
        })
        col.addView(broadcastCard)

        scroll.addView(col)
        rootContainer.addView(scroll)
    }

    private fun openRidersValidityDialog() {
        db.reference.child("riders").limitToFirst(50)
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val labels = mutableListOf<String>()
                    val mobiles = mutableListOf<String>()
                    for (child in snapshot.children) {
                        val mob = child.key ?: continue
                        val name = child.child("name").getValue(String::class.java) ?: "Rider"
                        val days = child.child("validityDays").getValue(Int::class.java) ?: 0
                        val trial = child.child("isFreeTrial").getValue(Boolean::class.java) ?: false
                        val modeTag = if (trial) "Trial" else "Sub"
                        labels.add("$name ($mob) • $modeTag: ${days}d left")
                        mobiles.add(mob)
                    }
                    if (labels.isEmpty()) {
                        labels.add("$riderName ($riderMobile) • ${if (isFreeTrial) "Trial" else "Sub"}: ${validityDaysLeft}d left")
                        mobiles.add(riderMobile)
                    }

                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Riders & Subscription/Trial Validity")
                        .setItems(labels.toTypedArray()) { _, which ->
                            showApproveRiderDaysDialog(mobiles[which])
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun showApproveRiderDaysDialog(targetMobile: String) {
        val daysInput = EditText(this).apply {
            hint = "Enter validity days (e.g. 30)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("30")
        }
        AlertDialog.Builder(this)
            .setTitle("Approve & Set Validity ($targetMobile)")
            .setView(daysInput)
            .setPositiveButton("Approve Now") { _, _ ->
                val days = daysInput.text.toString().toIntOrNull() ?: 30
                db.reference.child("riders").child(targetMobile).updateChildren(
                    mapOf(
                        "validityDays" to days,
                        "isFreeTrial" to false,
                        "approved" to true
                    )
                )
                Toast.makeText(this, "Approved $days days for $targetMobile", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPaymentRequestActionDialog(
        reqId: String,
        rName: String,
        rMobile: String,
        amount: Int,
        planDays: Int
    ) {
        AlertDialog.Builder(this)
            .setTitle("Payment Request • $rName ($rMobile)")
            .setMessage("Plan: $planDays Days • Amount: ₹$amount")
            .setPositiveButton("Approve Instant") { _, _ ->
                db.reference.child("payment_requests").child(reqId).child("status").setValue("APPROVED")
                db.reference.child("riders").child(rMobile).updateChildren(
                    mapOf(
                        "validityDays" to planDays,
                        "isFreeTrial" to false,
                        "approved" to true
                    )
                )
                db.reference.child("stats").child("totalEarning")
                    .runTransaction(object : Transaction.Handler {
                        override fun doTransaction(currentData: MutableData): Transaction.Result {
                            val cur = currentData.getValue(Int::class.java) ?: 0
                            currentData.value = cur + amount
                            return Transaction.Result.success(currentData)
                        }

                        override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {}
                    })
                Toast.makeText(this, "Payment approved & rider validity updated", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel Request") { _, _ ->
                db.reference.child("payment_requests").child(reqId).child("status").setValue("CANCELLED")
                Toast.makeText(this, "Payment request cancelled", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun openAdminReferSettingsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val refDaysInput = EditText(this).apply {
            hint = "Referrer bonus days"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(referrerBonusDays.toString())
        }
        val newDaysInput = EditText(this).apply {
            hint = "New rider bonus days"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(newRiderBonusDays.toString())
        }
        box.addView(refDaysInput)
        box.addView(newDaysInput)

        AlertDialog.Builder(this)
            .setTitle("3D Refer & Earn Bonus Days")
            .setView(box)
            .setPositiveButton("Save Locked") { _, _ ->
                referrerBonusDays = refDaysInput.text.toString().toIntOrNull() ?: referrerBonusDays
                newRiderBonusDays = newDaysInput.text.toString().toIntOrNull() ?: newRiderBonusDays
                saveLocalState()
                db.reference.child("config").child("refer_settings").setValue(
                    mapOf(
                        "enabled" to referEnabled,
                        "referrerBonusDays" to referrerBonusDays,
                        "newRiderBonusDays" to newRiderBonusDays
                    )
                )
                Toast.makeText(this, "Refer bonus days saved", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openAdminSendMediaToRiderDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val mobileInput = EditText(this).apply {
            hint = "Rider Mobile"
            setText(riderMobile)
        }
        val textInput = EditText(this).apply {
            hint = "Message to rider (auto-deletes in 12h)..."
        }
        box.addView(mobileInput)
        box.addView(textInput)

        AlertDialog.Builder(this)
            .setTitle("Send Message / HD Photo / Audio (12h)")
            .setView(box)
            .setPositiveButton("Send Text") { _, _ ->
                val mob = mobileInput.text.toString().trim()
                val msg = textInput.text.toString().trim()
                if (mob.isNotEmpty() && msg.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    db.reference.child("rider_inbox").child(mob).push().setValue(
                        mapOf(
                            "type" to "TEXT",
                            "text" to msg,
                            "createdAt" to now,
                            "expiresAt" to (now + TWELVE_HOURS_MS)
                        )
                    )
                }
            }
            .setNeutralButton("Pick HD Photo") { _, _ ->
                riderMobile = mobileInput.text.toString().trim().ifBlank { riderMobile }
                pendingMediaTarget = "admin_photo"
                pickImageLauncher.launch("image/*")
            }
            .setNegativeButton("Pick Audio File") { _, _ ->
                riderMobile = mobileInput.text.toString().trim().ifBlank { riderMobile }
                pendingMediaTarget = "admin_audio"
                pickAudioLauncher.launch("audio/*")
            }
            .show()
    }

    private fun sendAdminHdPhoto(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val now = System.currentTimeMillis()
            db.reference.child("rider_inbox").child(riderMobile).push().setValue(
                mapOf(
                    "type" to "HD_PHOTO",
                    "text" to "HD Photo from Admin",
                    "photoBase64" to encoded,
                    "createdAt" to now,
                    "expiresAt" to (now + TWELVE_HOURS_MS)
                )
            )
            Toast.makeText(this, "HD photo sent to rider (12h expiry)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendAdminAudioFile(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val now = System.currentTimeMillis()
            db.reference.child("rider_inbox").child(riderMobile).push().setValue(
                mapOf(
                    "type" to "AUDIO_FILE",
                    "text" to "Audio File from Admin",
                    "audioBase64" to encoded,
                    "createdAt" to now,
                    "expiresAt" to (now + TWELVE_HOURS_MS)
                )
            )
            Toast.makeText(this, "Audio file sent to rider (12h expiry)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openRiderSubmissionDialog(
        sender: String,
        mobile: String,
        type: String,
        text: String,
        photoBase64: String?,
        audioBase64: String?
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        box.addView(TextView(this).apply {
            text = "From: $sender ($mobile)\nType: $type\nNote: $text"
        })

        var decodedBitmap: Bitmap? = null
        if (!photoBase64.isNullOrBlank()) {
            val imgBytes = Base64.decode(photoBase64, Base64.DEFAULT)
            decodedBitmap = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size)
            if (decodedBitmap != null) {
                box.addView(ImageView(this).apply {
                    setImageBitmap(decodedBitmap)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(220)
                    ).apply { topMargin = dp(8) }
                })
            }
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Rider Submission")
            .setView(box)
            .setNegativeButton("Close", null)

        if (decodedBitmap != null) {
            val bmpToSave = decodedBitmap
            builder.setPositiveButton("Download HD Photo") { _, _ ->
                saveBitmapToGalleryHd(bmpToSave, "captain_swan_hd_${System.currentTimeMillis()}.jpg")
            }
        }
        if (!audioBase64.isNullOrBlank()) {
            builder.setNeutralButton("Play Audio") { _, _ ->
                playBase64Audio(audioBase64)
            }
        }
        builder.show()
    }

    private fun playBase64Audio(base64Audio: String) {
        try {
            val tempFile = File(cacheDir, "play_audio_${System.currentTimeMillis()}.m4a")
            FileOutputStream(tempFile).use { it.write(Base64.decode(base64Audio, Base64.DEFAULT)) }
            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
                start()
            }
            mp.setOnCompletionListener { it.release() }
        } catch (e: Exception) {
            Toast.makeText(this, "Audio play error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveBitmapToGalleryHd(bitmap: Bitmap, fileName: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CaptainSWANPro")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
                contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                }
                Toast.makeText(this, "HD Photo saved to Gallery", Toast.LENGTH_SHORT).show()
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "CaptainSWANPro")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                }
                Toast.makeText(this, "HD Photo saved: ${file.absolutePath}", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // =========================================================================
    // LIVE CALLING (Kiring-Kiring Ringing, Timer, Loudspeaker, Admin-Only Mute)
    // =========================================================================
    private fun startCallToAdmin() {
        db.reference.child("live_calls").child(riderMobile).setValue(
            mapOf("status" to "RINGING", "caller" to "Rider ($riderName)", "at" to System.currentTimeMillis())
        )
        showLiveCallScreen(peerLabel = "Admin Live Line", allowMuteButton = false)
    }

    private fun startCallToRider(targetMobile: String) {
        db.reference.child("live_calls").child(targetMobile).setValue(
            mapOf("status" to "RINGING", "caller" to "Admin", "at" to System.currentTimeMillis())
        )
        showLiveCallScreen(peerLabel = "Rider ($targetMobile)", allowMuteButton = true)
    }

    private fun showIncomingCallDialog(caller: String, channelMobile: String) {
        playKiringRingingSound()
        AlertDialog.Builder(this)
            .setTitle("📞 Incoming Call • $caller")
            .setMessage("Captain SWAN pro Live Voice")
            .setPositiveButton("ACCEPT") { _, _ ->
                stopKiringRingingSound()
                db.reference.child("live_calls").child(channelMobile).child("status").setValue("CONNECTED")
                showLiveCallScreen(peerLabel = caller, allowMuteButton = isAdminMode)
            }
            .setNegativeButton("DISCONNECT") { _, _ ->
                stopKiringRingingSound()
                db.reference.child("live_calls").child(channelMobile).child("status").setValue("ENDED")
            }
            .show()
    }

    private fun showLiveCallScreen(peerLabel: String, allowMuteButton: Boolean) {
        isCallConnected = true
        isCallMuted = false
        callStartMs = System.currentTimeMillis()
        applyAudioRouting()
        startLiveVoiceStreaming()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(Color.parseColor("#141008"))
        }

        val timerTv = TextView(this).apply {
            text = "00:00"
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        callTimerTextView = timerTv
        box.addView(timerTv)

        val speakerBtn = makeDarkCardButton(
            if (isLoudspeakerOn) "🔊 Loudspeaker: ON" else "🔈 Loudspeaker: OFF"
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply { topMargin = dp(12) }
        }
        speakerBtn.setOnClickListener {
            isLoudspeakerOn = !isLoudspeakerOn
            speakerBtn.text = if (isLoudspeakerOn) "🔊 Loudspeaker: ON" else "🔈 Loudspeaker: OFF"
            applyAudioRouting()
        }
        box.addView(speakerBtn)

        // Mute button ONLY in Admin panel; Rider panel does NOT have mute button
        if (allowMuteButton) {
            val muteBtn = makeDarkCardButton("🎙 Mute: OFF").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(44)
                ).apply { topMargin = dp(8) }
            }
            muteBtn.setOnClickListener {
                isCallMuted = !isCallMuted
                muteBtn.text = if (isCallMuted) "🔇 Mute: ON" else "🎙 Mute: OFF"
            }
            box.addView(muteBtn)
        }

        AlertDialog.Builder(this)
            .setTitle("Live Voice • $peerLabel")
            .setView(box)
            .setPositiveButton("DISCONNECT") { _, _ ->
                stopLiveCallAudioAndTimers()
                db.reference.child("live_calls").child(riderMobile).child("status").setValue("ENDED")
            }
            .show()
    }

    private fun playKiringRingingSound() {
        try {
            stopKiringRingingSound()
            val alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtoneMediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@MainActivity, alertUri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
        }
    }

    private fun stopKiringRingingSound() {
        try {
            ringtoneMediaPlayer?.stop()
            ringtoneMediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            ringtoneMediaPlayer = null
        }
    }

    private fun applyAudioRouting() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = isLoudspeakerOn
    }

    private fun startLiveVoiceStreaming() {
        if (isStreamingLiveVoice) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            audioRecordStream = recorder
            isStreamingLiveVoice = true
            recorder.startRecording()

            Thread {
                val buf = ByteArray(minBuf)
                while (isStreamingLiveVoice && isCallConnected) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0 && !isCallMuted) {
                        val b64 = Base64.encodeToString(buf.copyOf(read), Base64.NO_WRAP)
                        db.reference.child("live_voice_stream").child(riderMobile).setValue(b64)
                    }
                }
            }.start()
        } catch (_: Exception) {
            isStreamingLiveVoice = false
        }
    }

    private fun stopLiveCallAudioAndTimers() {
        isCallConnected = false
        isStreamingLiveVoice = false
        callStartMs = 0L
        stopKiringRingingSound()
        try {
            audioRecordStream?.stop()
            audioRecordStream?.release()
        } catch (_: Exception) {
        } finally {
            audioRecordStream = null
        }
    }

    private fun syncRiderRulesToFirebase() {
        if (riderMobile.isBlank()) return
        db.reference.child("riders").child(riderMobile).child("rules").setValue(
            mapOf(
                "autoAccept" to autoAcceptOn,
                "openRideMode" to openRideModeOn,
                "pickupFilterOn" to pickupFilterOn,
                "maxPickupKm" to maxPickupKm,
                "dropFilterOn" to dropFilterOn,
                "maxDropKm" to maxDropKm,
                "minFareFilterOn" to minFareFilterOn,
                "minFareAmount" to minFareAmount
            )
        )
    }

    // =========================================================================
    // UI HELPERS
    // =========================================================================
    private fun makeGoldButton(label: String, bgHex: String, textHex: String): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor(bgHex))
            }
        }
    }

    private fun makeDarkCardButton(label: String): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            background = goldBorderDrawable(radiusDp = 10, fillColor = "#17130A")
        }
    }

    private fun makeMetricCard(title: String, valueView: TextView): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = goldBorderDrawable(radiusDp = 12, fillColor = "#16120A")
            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.parseColor("#E5D8B0"))
                textSize = 12f
                gravity = Gravity.CENTER
            })
            addView(valueView.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }
    }

    private fun makeFilterRow(
        title: String,
        defaultVal: String,
        defaultOn: Boolean,
        onChanged: (String, Boolean) -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }

            val lbl = TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.parseColor("#FDE68A"))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val edit = EditText(this@MainActivity).apply {
                setText(defaultVal)
                setTextColor(Color.WHITE)
                textSize = 13f
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                background = goldBorderDrawable(radiusDp = 8, fillColor = "#0D0B07")
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    rightMargin = dp(8)
                }
            }
            val sw = Switch(this@MainActivity).apply {
                isChecked = defaultOn
            }

            edit.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) onChanged(edit.text.toString().trim(), sw.isChecked)
            }
            sw.setOnCheckedChangeListener { _, isChecked ->
                onChanged(edit.text.toString().trim(), isChecked)
            }

            addView(lbl)
            addView(edit)
            addView(sw)
        }
    }

    private fun goldBorderDrawable(radiusDp: Int, fillColor: String): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillColor))
            setStroke(dp(1), Color.parseColor("#A17A1E"))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(timerRunnable)
        rejectRecordedAudio()
        stopLiveCallAudioAndTimers()
    }
}
