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
import com.riderspecial.app.R
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    companion object {
        private const val PREFS_NAME = "captain_swan_prefs"
        private const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
        private const val MAX_VOICE_MS = 120_000L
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

    private var mediaRecorder: MediaRecorder? = null
    private var recordedAudioFile: File? = null
    private var isRecordingVoice: Boolean = false
    private var recordStartMs: Long = 0L
    private var recordTimerTextView: TextView? = null

    private var isCallConnected: Boolean = false
    private var isCallMuted: Boolean = false
    private var isLoudspeakerOn: Boolean = true
    private var callStartMs: Long = 0L
    private var callTimerTextView: TextView? = null
    private var ringtoneMediaPlayer: MediaPlayer? = null
    private var audioRecordStream: AudioRecord? = null
    private var isStreamingLiveVoice: Boolean = false

    private var pendingMediaTarget: String = ""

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
