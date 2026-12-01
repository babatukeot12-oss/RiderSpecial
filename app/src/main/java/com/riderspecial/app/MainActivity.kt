package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {

    private enum class VehicleCategory(val key: String, val label: String, val accentHex: String) {
        BIKE("bike", "Bike", "#EAB308"),
        AUTO("auto", "Auto", "#FACC15"),
        CAB("cab", "Cab", "#F59E0B"),
        E_RICKSHAW("e_rickshaw", "E-Rickshaw", "#FBBF24"),
        EV_SCOOTY("ev_scooty", "EV Scooty", "#FDE047"),
        SCOOTY("scooty", "Scooty", "#D97706"),
        GO_GO("go_go", "Go-Go", "#EAB308");

        companion object {
            fun fromKey(raw: String?): VehicleCategory? {
                val norm = raw?.trim()?.lowercase(Locale.US)?.replace("-", "_")?.replace(" ", "_") ?: return null
                return when (norm) {
                    "bike", "motorcycle", "splendor" -> BIKE
                    "auto", "autorickshaw", "auto_rickshaw", "three_wheeler", "3w" -> AUTO
                    "cab", "car", "taxi" -> CAB
                    "e_rickshaw", "erickshaw", "e_auto", "toto" -> E_RICKSHAW
                    "ev", "ev_scooty", "evscooty", "electric_scooty", "electric_scooter" -> EV_SCOOTY
                    "scooty", "scooter", "petrol_scooty" -> SCOOTY
                    "go_go", "gogo" -> GO_GO
                    else -> null
                }
            }

            fun safeLabel(raw: String?): String = fromKey(raw)?.label ?: "Bike"
        }
    }

    private enum class GlowingFeatureIcon(val accentHex: String, val glowHex: String) {
        AI_HELP("#FACC15", "#FEF08A"),
        OLA_RAPIDO("#EAB308", "#FDE047"),
        SOUND_TTS("#F59E0B", "#FCD34D"),
        AUTO_ACCEPT("#FBBF24", "#FEF9C3"),
        SCREENSHOT("#D97706", "#FDE68A")
    }

    private enum class SocialPlatformIcon(val accentHex: String, val glowHex: String) {
        FACEBOOK("#3B82F6", "#93C5FD"),
        WHATSAPP("#22C55E", "#86EFAC"),
        TELEGRAM("#38BDF8", "#BAE6FD"),
        YOUTUBE("#EF4444", "#FCA5A5")
    }

    private val currentAppVersionCode = 2
    private val adminPassport = "dinakeot1990"
    private var configurableTrialDays = 3L

    private var plan1MonthPrice = 49
    private var plan2MonthPrice = 70
    private var plan3MonthPrice = 99
    private val dailyTargetRs = 2000

    private var adminMaxDotsAllowed = 30
    private var autoSlideEnabledGlobal = true

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var selectedLang = "HI"
    private var onNextTtsDone: (() -> Unit)? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingAiVoiceStart: (() -> Unit)? = null

    private var fbUrl = ""
    private var waUrl = ""
    private var tgUrl = "https://t.me/captain_smart_pro"
    private var ytUrl = ""
    private var updateTelegramUrl = ""
    private var updateWhatsappGroupUrl = ""

    private var requiredMinVersionCode = 1
    private var updateDeadlineMillis = 0L

    private var broadcastMessage = ""
    private var customAboutText = ""
    private var customQrTitle = "UPI / Rider Payment QR"
    private var customQrBase64 = ""
    private var sbiUpiId = "9954681428@naviaxis"
    private var payeeName = "Dina Keot"

    private var updateEnabledFlag = false
    private var updateReleasedAtMillis = 0L
    private var updateDelayHours = 24L

    private var pendingPhotoCallback: ((String) -> Unit)? = null
    private var pendingEngineActivateCallback: (() -> Unit)? = null
    private val reqPickImage = 4091
    private val reqEngineLocationPerm = 4092
    private val reqAudioPerm = 4093
    private var lastNotifiedMsgKey = ""
    private var lowBatteryAlertSpoken = false

    private var latestLat: Double? = null
    private var latestLng: Double? = null
    private var lastLocationFixTime: Long = 0L
    private var lastMovementText: String = "Live"

    private val locationHandler = Handler(Looper.getMainLooper())
    private var isLocationLoopRunning = false
    private var activeLocationRiderId: String? = null
    private var activeLocationRiderName: String = ""
    private var activeLocationVehicleKey: String? = null
    private var activeLocationPhotoB64: String = ""
    private var activeLocationHardwareId: String = ""

    private var onResumeRefreshCallback: (() -> Unit)? = null

    private var overlayWindowManager: WindowManager? = null
    private var floatingBubbleView: View? = null
    private var floatingBarView: View? = null
    private val floatingDotViews = mutableListOf<TextView>()
    private var isFloatingBarExpanded = false

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (isLocationMocked(location)) return
            if (location.latitude != 0.0 || location.longitude != 0.0) {
                val prevLat = latestLat
                val prevLng = latestLng
                latestLat = location.latitude
                latestLng = location.longitude
                lastLocationFixTime = System.currentTimeMillis()
                lastMovementText = if (prevLat != null && prevLng != null) {
                    val moved = FloatArray(1)
                    Location.distanceBetween(prevLat, prevLng, location.latitude, location.longitude, moved)
                    if (moved[0] > 8f) "Moving" else "Stopped"
                } else {
                    "Live"
                }
                val rId = activeLocationRiderId
                if (isLocationLoopRunning && !rId.isNullOrBlank() && hasRiderLocationPermission(this@MainActivity)) {
                    pushRiderLiveLocation(
                        ctx = this@MainActivity,
                        riderId = rId,
                        riderName = activeLocationRiderName,
                        vehicleKey = activeLocationVehicleKey,
                        photoB64 = activeLocationPhotoB64,
                        hardwareId = activeLocationHardwareId
                    )
                }
            }
        }
        @Deprecated("Deprecated in Android")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val locationRunnable = object : Runnable {
        override fun run() {
            if (!isLocationLoopRunning) return
            val rId = activeLocationRiderId
            if (!rId.isNullOrBlank() && hasRiderLocationPermission(this@MainActivity) && isDeviceLocationEnabled(this@MainActivity)) {
                pushRiderLiveLocation(
                    ctx = this@MainActivity,
                    riderId = rId,
                    riderName = activeLocationRiderName,
                    vehicleKey = activeLocationVehicleKey,
                    photoB64 = activeLocationPhotoB64,
                    hardwareId = activeLocationHardwareId
                )
            }
            locationHandler.postDelayed(this, 8_000L)
        }
    }

    private val bgDark = Color.parseColor("#070709")
    private val headerDark = Color.parseColor("#110E07")
    private val cardDark = Color.parseColor("#14110A")
    private val cardElevated = Color.parseColor("#1E180C")
    private val borderSlate = Color.parseColor("#8A6914")
    private val accentGreen = Color.parseColor("#166534")
    private val accentGreenBright = Color.parseColor("#FACC15")
    private val accentBlue = Color.parseColor("#3A2B07")
    private val accentPurple = Color.parseColor("#4A3506")
    private val accentRed = Color.parseColor("#991B1B")
    private val accentGold = Color.parseColor("#FACC15")
    private val accentTeal = Color.parseColor("#2B2107")
    private val textWhite = Color.parseColor("#FFFBEB")
    private val textMuted = Color.parseColor("#C7B47B")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ctx: Context = this
        createChatNotificationChannel(ctx)
        startRiderMessageWatcher(ctx)

        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        selectedLang = prefs.getString("app_lang", "HI") ?: "HI"

        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyTtsLanguageAndSoftVoice()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        val cb = onNextTtsDone
                        if (cb != null) {
                            onNextTtsDone = null
                            runOnUiThread { cb() }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val cb = onNextTtsDone
                        if (cb != null) {
                            onNextTtsDone = null
                            runOnUiThread { cb() }
                        }
                    }
                })
                ttsReady = true
            }
        }

        val hardwareId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "unknown_device"

        loadAndStart(ctx, hardwareId)
    }

    override fun onResume() {
        super.onResume()
        onResumeRefreshCallback?.invoke()
    }

    private fun canDrawOverlay(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(ctx)
        } else {
            true
        }
    }

    private fun openOverlayPermissionScreen(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                )
                ctx.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Enable Display over other apps for Captain Smart Pro", Toast.LENGTH_LONG).show()
        }
    }

    private fun makeOverlayWindowParams(
        xPos: Int,
        yPos: Int,
        focusable: Boolean,
        sizePx: Int = WindowManager.LayoutParams.WRAP_CONTENT
    ): WindowManager.LayoutParams {
        val typeFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val baseFlags = if (focusable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        return WindowManager.LayoutParams(
            sizePx,
            sizePx,
            typeFlag,
            baseFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }
    }

    private fun rebuildFloatingDots(appCtx: Context, wm: WindowManager, count: Int) {
        floatingDotViews.forEach { v -> try { wm.removeView(v) } catch (_: Exception) {} }
        floatingDotViews.clear()

        val prefs = appCtx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val safeCount = count.coerceIn(1, maxDots)
        val screenW = appCtx.resources.displayMetrics.widthPixels.coerceAtLeast(400)
        val screenH = appCtx.resources.displayMetrics.heightPixels.coerceAtLeast(600)

        for (i in 0 until safeCount) {
            val defX = ((screenW * 0.25f) + ((i % 4) * 140f)).toInt()
            val defY = ((screenH * 0.28f) + ((i / 4) * 150f)).toInt()
            val dx = prefs.getInt("dot_x_$i", defX)
            val dy = prefs.getInt("dot_y_$i", defY)

            val dotParams = makeOverlayWindowParams(dx, dy, focusable = false, sizePx = 88)
            val dotView = TextView(appCtx).apply {
                text = "${i + 1}"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(4, accentGold)
                }
            }

            var downX = 0f
            var downY = 0f
            var winX = 0
            var winY = 0
            dotView.setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        winX = dotParams.x
                        winY = dotParams.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        dotParams.x = (winX + (ev.rawX - downX).toInt()).coerceAtLeast(0)
                        dotParams.y = (winY + (ev.rawY - downY).toInt()).coerceAtLeast(0)
                        try { wm.updateViewLayout(dotView, dotParams) } catch (_: Exception) {}
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt("dot_x_$i", dotParams.x)
                            .putInt("dot_y_$i", dotParams.y)
                            .apply()
                        true
                    }
                    else -> false
                }
            }

            try {
                wm.addView(dotView, dotParams)
                floatingDotViews.add(dotView)
            } catch (_: WindowManager.BadTokenException) {
                removeFloatingOverlay(appCtx)
                prefs.edit()
                    .putBoolean("floating_overlay_active", false)
                    .putBoolean("auto_accept_live", false)
                    .apply()
                break
            } catch (_: Exception) {
            }
        }
    }

    private fun removeFloatingOverlay(ctx: Context) {
        val wm = overlayWindowManager ?: (ctx.applicationContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
        floatingDotViews.forEach { v -> try { wm?.removeView(v) } catch (_: Exception) {} }
        floatingDotViews.clear()
        floatingBarView?.let { v ->
            try { wm?.removeView(v) } catch (_: Exception) {}
        }
        floatingBarView = null
        floatingBubbleView?.let { v ->
            try { wm?.removeView(v) } catch (_: Exception) {}
        }
        floatingBubbleView = null
        isFloatingBarExpanded = false
    }

    private fun showFloatingBubbleOverlay(ctx: Context, onStateSync: () -> Unit) {
        val appCtx = ctx.applicationContext
        val prefs = appCtx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)

        if (!canDrawOverlay(appCtx)) {
            openOverlayPermissionScreen(ctx)
            return
        }

        val wm = (appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        overlayWindowManager = wm
        removeFloatingOverlay(appCtx)

        val startX = prefs.getInt("float_x", 24)
        val startY = prefs.getInt("float_y", 360)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val curDots = prefs.getInt("rider_dot_count", minOf(5, maxDots)).coerceIn(1, maxDots)

        val bubbleParams = makeOverlayWindowParams(startX, startY, focusable = false)
        val bubbleContainer = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(cardElevated, accentGold, 40f)
            setPadding(12, 12, 12, 12)
            addView(ImageView(appCtx).apply {
                setImageDrawable(createGlowingFeatureDrawable(GlowingFeatureIcon.AUTO_ACCEPT, 68))
                layoutParams = LinearLayout.LayoutParams(56, 56)
            })
            addView(TextView(appCtx).apply {
                text = "MULTI TAP"
                textSize = 9f
                setTypeface(null, Typeface.BOLD)
                setTextColor(accentGold)
                gravity = Gravity.CENTER
                setPadding(0, 2, 0, 0)
            })
        }

        var downRawX = 0f
        var downRawY = 0f
        var downWinX = 0
        var downWinY = 0
        var moved = false

        bubbleContainer.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downWinX = bubbleParams.x
                    downWinY = bubbleParams.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) {
                        moved = true
                    }
                    bubbleParams.x = (downWinX + dx).coerceAtLeast(0)
                    bubbleParams.y = (downWinY + dy).coerceAtLeast(0)
                    try {
                        wm.updateViewLayout(bubbleContainer, bubbleParams)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit()
                        .putInt("float_x", bubbleParams.x)
                        .putInt("float_y", bubbleParams.y)
                        .apply()
                    if (!moved) {
                        toggleFloatingControlBar(appCtx, wm, bubbleParams.x + 150, bubbleParams.y, onStateSync)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(bubbleContainer, bubbleParams)
            floatingBubbleView = bubbleContainer
            rebuildFloatingDots(appCtx, wm, curDots)
            prefs.edit().putBoolean("floating_overlay_active", true).apply()
            onStateSync()
        } catch (_: WindowManager.BadTokenException) {
            removeFloatingOverlay(appCtx)
            prefs.edit()
                .putBoolean("floating_overlay_active", false)
                .putBoolean("auto_accept_live", false)
                .apply()
            onStateSync()
            Toast.makeText(
                appCtx,
                "Overlay blocked by phone/OS: BadTokenException",
                Toast.LENGTH_LONG
            ).show()
        } catch (ex: Exception) {
            removeFloatingOverlay(appCtx)
            prefs.edit()
                .putBoolean("floating_overlay_active", false)
                .putBoolean("auto_accept_live", false)
                .apply()
            onStateSync()
            Toast.makeText(
                appCtx,
                "Overlay blocked by phone/OS: ${ex.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun toggleFloatingControlBar(
        appCtx: Context,
        wm: WindowManager,
        barX: Int,
        barY: Int,
        onStateSync: () -> Unit
    ) {
        if (isFloatingBarExpanded) {
            floatingBarView?.let { v ->
                try { wm.removeView(v) } catch (_: Exception) {}
            }
            floatingBarView = null
            isFloatingBarExpanded = false
            return
        }

        val prefs = appCtx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        var curDots = prefs.getInt("rider_dot_count", minOf(5, maxDots)).coerceIn(1, maxDots)
        var isRunning = prefs.getBoolean("auto_accept_live", false)
        var slideOn = prefs.getBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal)

        val barParams = makeOverlayWindowParams(barX.coerceAtLeast(16), barY.coerceAtLeast(60), focusable = false)
        val bar = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgDark, accentGold, 22f)
            setPadding(12, 14, 12, 14)
        }

        val statusTv = TextView(appCtx).apply {
            text = "${if (isRunning) "▶ ON" else "⏸ OFF"} • P:$curDots/$maxDots"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }

        fun makeBarBtn(label: String, bgCol: Int, onClick: () -> Unit): Button {
            return Button(appCtx).apply {
                text = label
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = make3dPill(bgCol, borderSlate, 14f)
                setPadding(12, 8, 12, 8)
                layoutParams = LinearLayout.LayoutParams(92, 74).apply { bottomMargin = 8 }
                setOnClickListener { onClick() }
            }
        }

        lateinit var playBtn: Button
        playBtn = makeBarBtn(if (isRunning) "⏸" else "▶", if (isRunning) accentGreen else accentBlue) {
            if (!isAccessibilityEnabledForThisApp(appCtx)) {
                Toast.makeText(
                    appCtx,
                    "Turn ON Captain Smart Pro in Downloaded apps (Accessibility)",
                    Toast.LENGTH_LONG
                ).show()
                openAccessibilityScreen(appCtx)
                return@makeBarBtn
            }
            isRunning = !isRunning
            prefs.edit()
                .putBoolean("engine_activated_live", true)
                .putBoolean("auto_accept_live", isRunning)
                .apply()
            playBtn.text = if (isRunning) "⏸" else "▶"
            playBtn.background = make3dPill(if (isRunning) accentGreen else accentBlue, borderSlate, 14f)
            statusTv.text = "${if (isRunning) "▶ ON" else "⏸ OFF"} • P:$curDots/$maxDots"
            onStateSync()
        }

        val plusBtn = makeBarBtn("+", cardElevated) {
            val latestMax = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            if (curDots >= latestMax) {
                Toast.makeText(appCtx, "Admin limit: $latestMax points", Toast.LENGTH_SHORT).show()
                return@makeBarBtn
            }
            curDots = (curDots + 1).coerceIn(1, latestMax)
            prefs.edit().putInt("rider_dot_count", curDots).apply()
            rebuildFloatingDots(appCtx, wm, curDots)
            statusTv.text = "${if (isRunning) "▶ ON" else "⏸ OFF"} • P:$curDots/$latestMax"
            onStateSync()
        }

        val minusBtn = makeBarBtn("−", cardElevated) {
            val latestMax = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            curDots = (curDots - 1).coerceIn(1, latestMax)
            prefs.edit().putInt("rider_dot_count", curDots).apply()
            rebuildFloatingDots(appCtx, wm, curDots)
            statusTv.text = "${if (isRunning) "▶ ON" else "⏸ OFF"} • P:$curDots/$latestMax"
            onStateSync()
        }

        lateinit var slideBtn: Button
        slideBtn = makeBarBtn(if (slideOn) "⇄ ON" else "⇄ OFF", if (slideOn) accentPurple else cardElevated) {
            slideOn = !slideOn
            autoSlideEnabledGlobal = slideOn
            prefs.edit().putBoolean("auto_slide_enabled_global", slideOn).apply()
            slideBtn.text = if (slideOn) "⇄ ON" else "⇄ OFF"
            slideBtn.background = make3dPill(if (slideOn) accentPurple else cardElevated, borderSlate, 14f)
            onStateSync()
        }

        val closeBtn = makeBarBtn("✕", accentRed) {
            prefs.edit()
                .putBoolean("floating_overlay_active", false)
                .putBoolean("auto_accept_live", false)
                .apply()
            removeFloatingOverlay(appCtx)
            onStateSync()
        }

        bar.addView(statusTv)
        bar.addView(playBtn)
        bar.addView(plusBtn)
        bar.addView(minusBtn)
        bar.addView(slideBtn)
        bar.addView(closeBtn)

        var barDownRawX = 0f
        var barDownRawY = 0f
        var barDownX = 0
        var barDownY = 0
        bar.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    barDownRawX = ev.rawX
                    barDownRawY = ev.rawY
                    barDownX = barParams.x
                    barDownY = barParams.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    barParams.x = (barDownX + (ev.rawX - barDownRawX).toInt()).coerceAtLeast(0)
                    barParams.y = (barDownY + (ev.rawY - barDownRawY).toInt()).coerceAtLeast(0)
                    try { wm.updateViewLayout(bar, barParams) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(bar, barParams)
            floatingBarView = bar
            isFloatingBarExpanded = true
        } catch (_: Exception) {
        }
    }

    private fun refreshInScreenDraggableDots(
        ctx: Context,
        parentContainer: FrameLayout,
        dotCount: Int
    ) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val safeCount = dotCount.coerceIn(1, maxDots)

        val toRemove = mutableListOf<View>()
        for (i in 0 until parentContainer.childCount) {
            val child = parentContainer.getChildAt(i)
            val tagStr = child.tag?.toString() ?: ""
            if (tagStr.startsWith("csp_inscreen_dot_")) {
                toRemove.add(child)
            }
        }
        toRemove.forEach { parentContainer.removeView(it) }

        val w = parentContainer.width.takeIf { it > 200 } ?: ctx.resources.displayMetrics.widthPixels.coerceAtLeast(400)
        val h = parentContainer.height.takeIf { it > 300 } ?: ctx.resources.displayMetrics.heightPixels.coerceAtLeast(600)

        for (idx in 0 until safeCount) {
            val defX = ((w * 0.20f) + ((idx % 4) * 112f)).toInt().coerceAtLeast(16)
            val defY = ((h * 0.24f) + ((idx / 4) * 116f)).toInt().coerceAtLeast(40)
            val savedX = prefs.getInt("in_dot_x_$idx", defX)
            val savedY = prefs.getInt("in_dot_y_$idx", defY)

            val dotLp = FrameLayout.LayoutParams(84, 84, Gravity.TOP or Gravity.START).apply {
                leftMargin = savedX
                topMargin = savedY
            }

            val dotBtn = TextView(ctx).apply {
                tag = "csp_inscreen_dot_$idx"
                text = "${idx + 1}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#2563EB"))
                    setStroke(4, accentGold)
                }
                layoutParams = dotLp
            }

            var dRawX = 0f
            var dRawY = 0f
            var startLeft = 0
            var startTop = 0

            dotBtn.setOnTouchListener { v, ev ->
                val lp = v.layoutParams as FrameLayout.LayoutParams
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dRawX = ev.rawX
                        dRawY = ev.rawY
                        startLeft = lp.leftMargin
                        startTop = lp.topMargin
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.leftMargin = (startLeft + (ev.rawX - dRawX).toInt()).coerceIn(0, (w - 84).coerceAtLeast(0))
                        lp.topMargin = (startTop + (ev.rawY - dRawY).toInt()).coerceIn(0, (h - 84).coerceAtLeast(0))
                        v.layoutParams = lp
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt("in_dot_x_$idx", lp.leftMargin)
                            .putInt("in_dot_y_$idx", lp.topMargin)
                            .apply()
                        true
                    }
                    else -> false
                }
            }

            parentContainer.addView(dotBtn)
        }
    }

    private fun showInScreenSideTokenPanel(
        ctx: Context,
        parentContainer: FrameLayout,
        initialDots: Int,
        maxDots: Int,
        onDotsChanged: (Int) -> Unit
    ) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val safeMax = maxDots.coerceAtLeast(1)
        var curDots = initialDots.coerceIn(1, safeMax)
        var slideOn = prefs.getBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal)
        var isRunning = prefs.getBoolean("auto_accept_live", false)

        parentContainer.findViewWithTag<View>("csp_side_token_panel")?.let { old ->
            parentContainer.removeView(old)
        }

        val w = parentContainer.width.takeIf { it > 200 } ?: ctx.resources.displayMetrics.widthPixels.coerceAtLeast(400)
        val h = parentContainer.height.takeIf { it > 300 } ?: ctx.resources.displayMetrics.heightPixels.coerceAtLeast(600)

        val panelLp = FrameLayout.LayoutParams(
            132,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ).apply {
            leftMargin = prefs.getInt("side_panel_x", (w - 144).coerceAtLeast(8))
            topMargin = prefs.getInt("side_panel_y", (h * 0.34f).toInt().coerceAtLeast(24))
        }

        val panel = LinearLayout(ctx).apply {
            tag = "csp_side_token_panel"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgDark, accentGold, 18f)
            setPadding(10, 12, 10, 12)
            layoutParams = panelLp
        }

        val tokenBadge = TextView(ctx).apply {
            text = "P:$curDots/$safeMax"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }

        fun makeTokenBtn(label: String, bgCol: Int, onTap: () -> Unit): Button {
            return Button(ctx).apply {
                text = label
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = make3dPill(bgCol, borderSlate, 12f)
                setPadding(8, 6, 8, 6)
                layoutParams = LinearLayout.LayoutParams(100, 62).apply { bottomMargin = 6 }
                setOnClickListener { onTap() }
            }
        }

        lateinit var playTokenBtn: Button
        playTokenBtn = makeTokenBtn(if (isRunning) "⏸ ON" else "▶ OFF", if (isRunning) accentGreen else accentBlue) {
            isRunning = !isRunning
            prefs.edit()
                .putBoolean("engine_activated_live", true)
                .putBoolean("auto_accept_live", isRunning)
                .apply()
            playTokenBtn.text = if (isRunning) "⏸ ON" else "▶ OFF"
            playTokenBtn.background = make3dPill(if (isRunning) accentGreen else accentBlue, borderSlate, 12f)
        }

        val plusTokenBtn = makeTokenBtn("+", cardElevated) {
            val latestMax = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            if (curDots >= latestMax) {
                Toast.makeText(ctx, "Admin limit: $latestMax points", Toast.LENGTH_SHORT).show()
                return@makeTokenBtn
            }
            curDots = (curDots + 1).coerceIn(1, latestMax)
            prefs.edit().putInt("rider_dot_count", curDots).apply()
            tokenBadge.text = "P:$curDots/$latestMax"
            refreshInScreenDraggableDots(ctx, parentContainer, curDots)
            onDotsChanged(curDots)
        }

        val minusTokenBtn = makeTokenBtn("−", cardElevated) {
            val latestMax = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            curDots = (curDots - 1).coerceIn(1, latestMax)
            prefs.edit().putInt("rider_dot_count", curDots).apply()
            tokenBadge.text = "P:$curDots/$latestMax"
            refreshInScreenDraggableDots(ctx, parentContainer, curDots)
            onDotsChanged(curDots)
        }

        lateinit var slideTokenBtn: Button
        slideTokenBtn = makeTokenBtn(if (slideOn) "⇄ ON" else "⇄ OFF", if (slideOn) accentPurple else cardElevated) {
            slideOn = !slideOn
            autoSlideEnabledGlobal = slideOn
            prefs.edit().putBoolean("auto_slide_enabled_global", slideOn).apply()
            slideTokenBtn.text = if (slideOn) "⇄ ON" else "⇄ OFF"
            slideTokenBtn.background = make3dPill(if (slideOn) accentPurple else cardElevated, borderSlate, 12f)
        }

        val closeTokenBtn = makeTokenBtn("✕", accentRed) {
            parentContainer.findViewWithTag<View>("csp_side_token_panel")?.let { v ->
                parentContainer.removeView(v)
            }
            val dotViews = mutableListOf<View>()
            for (i in 0 until parentContainer.childCount) {
                val c = parentContainer.getChildAt(i)
                if ((c.tag?.toString() ?: "").startsWith("csp_inscreen_dot_")) {
                    dotViews.add(c)
                }
            }
            dotViews.forEach { parentContainer.removeView(it) }
        }

        var pDownX = 0f
        var pDownY = 0f
        var pStartLeft = 0
        var pStartTop = 0
        tokenBadge.setOnTouchListener { _, ev ->
            val lp = panel.layoutParams as FrameLayout.LayoutParams
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    pDownX = ev.rawX
                    pDownY = ev.rawY
                    pStartLeft = lp.leftMargin
                    pStartTop = lp.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.leftMargin = (pStartLeft + (ev.rawX - pDownX).toInt()).coerceIn(0, (w - 132).coerceAtLeast(0))
                    lp.topMargin = (pStartTop + (ev.rawY - pDownY).toInt()).coerceIn(0, (h - 280).coerceAtLeast(0))
                    panel.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit()
                        .putInt("side_panel_x", lp.leftMargin)
                        .putInt("side_panel_y", lp.topMargin)
                        .apply()
                    true
                }
                else -> false
            }
        }

        panel.addView(tokenBadge)
        panel.addView(playTokenBtn)
        panel.addView(plusTokenBtn)
        panel.addView(minusTokenBtn)
        panel.addView(slideTokenBtn)
        panel.addView(closeTokenBtn)
        parentContainer.addView(panel)
        refreshInScreenDraggableDots(ctx, parentContainer, curDots)
    }

    private fun applyGalleryOrMediaTapProfile(
        ctx: Context,
        mediaLabel: String,
        enableSwipe: Boolean,
        dotCount: Int
    ) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val safeDots = dotCount.coerceIn(1, maxDots)
        autoSlideEnabledGlobal = enableSwipe

        prefs.edit()
            .putString("active_media_tap_target", mediaLabel)
            .putInt("rider_dot_count", safeDots)
            .putBoolean("auto_slide_enabled_global", enableSwipe)
            .apply()

        val wm = overlayWindowManager
        if (floatingBubbleView != null && wm != null) {
            try {
                rebuildFloatingDots(ctx.applicationContext, wm, safeDots)
            } catch (_: Exception) {
            }
        }

        Toast.makeText(
            ctx,
            "Media/Gallery Tap Ready ($mediaLabel) • Dots: $safeDots/$maxDots • Swipe: ${if (enableSwipe) "ON" else "OFF"}",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun openGalleryMediaTapDialog(ctx: Context, onApplied: () -> Unit) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val curDots = prefs.getInt("rider_dot_count", minOf(2, maxDots)).coerceIn(1, maxDots)

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 18)
        }
        box.addView(TextView(ctx).apply {
            text = "Gallery / Photo / Video Auto-Tap Setup (Admin Max: $maxDots):"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 10)
        })

        val dotsEt = EditText(ctx).apply {
            hint = "Dots count (1 to $maxDots)"
            setText(curDots.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val swipeSw = Switch(ctx).apply {
            text = "Enable Swipe (⇄) on Gallery / Media"
            isChecked = prefs.getBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal)
        }

        box.addView(TextView(ctx).apply { text = "Number of Tap Points (1–$maxDots):" })
        box.addView(dotsEt)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        box.addView(swipeSw)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 12) })

        box.addView(Button(ctx).apply {
            text = "🖼️ Open Gallery & Apply Tap Points"
            setOnClickListener {
                val chosen = dotsEt.text.toString().trim().toIntOrNull()?.coerceIn(1, maxDots) ?: curDots
                applyGalleryOrMediaTapProfile(ctx, "Gallery", swipeSw.isChecked, chosen)
                onApplied()
                try {
                    val galleryIntent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                    ctx.startActivity(galleryIntent)
                } catch (_: Exception) {
                    Toast.makeText(ctx, "Gallery tap profile saved", Toast.LENGTH_SHORT).show()
                }
            }
        })

        AlertDialog.Builder(ctx)
            .setTitle("🖼️ Gallery / Photo / Video Tap")
            .setView(box)
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openQuickStatusAndPresetsDialog(ctx: Context, riderId: String, onUpdated: () -> Unit) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val curDots = prefs.getInt("rider_dot_count", 1).coerceIn(1, maxDots)
        val speedMs = prefs.getLong("repeat_tap_interval_ms", 450L)
        val accOk = isAccessibilityEnabledForThisApp(ctx)
        val ovOk = canDrawOverlay(ctx)
        val (batPct, charging) = getBatteryStatusInfo(ctx)
        val caught = prefs.getInt("auto_accepted_count", 0)
        val savedNote = prefs.getString("rider_profile_note", "") ?: ""
        val parcelOn = prefs.getBoolean("parcel_mode_on", false)

        val summary = """
Rider ID: $riderId
Mode: ${if (parcelOn) "Parcel Only" else "Ride / Multi"} • Points: $curDots / $maxDots • Speed: ${speedMs}ms
Accessibility: ${if (accOk) "ON" else "OFF"} | Overlay: ${if (ovOk) "ON" else "OFF"}
Battery: $batPct%${if (charging) " (Charging)" else ""} | Tap Count: $caught
Route / Note: ${if (savedNote.isBlank()) "None" else savedNote}
Note: Display must remain ON for screen gestures.
        """.trimIndent()

        AlertDialog.Builder(ctx)
            .setTitle("⚡ Monitor & Quick Presets")
            .setMessage(summary)
            .setPositiveButton("🎮 Game 1-Tap (Fast)") { _, _ ->
                prefs.edit()
                    .putBoolean("game_single_tap_mode", true)
                    .putBoolean("pickup_limit_on", false)
                    .putBoolean("drop_limit_on", false)
                    .putBoolean("fare_limit_on", false)
                    .putInt("rider_dot_count", 1)
                    .putLong("repeat_tap_interval_ms", 180L)
                    .apply()
                onUpdated()
                Toast.makeText(ctx, "Applied Game 1-Tap Fast Preset", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("🎯 Reset Dots to 1") { _, _ ->
                prefs.edit().putInt("rider_dot_count", 1).apply()
                onUpdated()
                Toast.makeText(ctx, "Dots reset to 1", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openRiderNoteAndTapStatsDialog(ctx: Context, riderId: String, onUpdated: () -> Unit) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 18)
        }
        val noteEt = EditText(ctx).apply {
            hint = "Go-To / Route / Area note (e.g. Home side / Avoid traffic)..."
            setText(prefs.getString("rider_profile_note", "") ?: "")
            minLines = 3
        }
        val tapCountTv = TextView(ctx).apply {
            text = "Recorded Auto-Tap Count: ${prefs.getInt("auto_accepted_count", 0)}"
            textSize = 12f
            setPadding(0, 10, 0, 6)
        }
        box.addView(noteEt)
        box.addView(tapCountTv)

        AlertDialog.Builder(ctx)
            .setTitle("📝 Route Note & Tap Counter ($riderId)")
            .setView(box)
            .setPositiveButton("Save Note") { _, _ ->
                prefs.edit().putString("rider_profile_note", noteEt.text.toString().trim()).apply()
                onUpdated()
                Toast.makeText(ctx, "Route / setup note saved", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Reset Tap Count") { _, _ ->
                prefs.edit().putInt("auto_accepted_count", 0).apply()
                onUpdated()
                Toast.makeText(ctx, "Tap count reset to 0", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun getBatteryStatusInfo(ctx: Context): Pair<Int, Boolean> {
        return try {
            val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            Pair(pct.coerceIn(0, 100), isCharging)
        } catch (_: Exception) {
            Pair(100, false)
        }
    }

    private fun isIgnoringBatteryOptimizations(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.isIgnoringBatteryOptimizations(ctx.packageName)
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
    }

    private fun openBatterySettingsScreen(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isIgnoringBatteryOptimizations(ctx)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${ctx.packageName}")
                }
                ctx.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        try {
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
            ctx.startActivity(appDetails)
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(ctx, "Open Phone Settings > Battery > Captain Smart Pro > No restrictions", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun isAccessibilityEnabledForThisApp(ctx: Context): Boolean {
        return try {
            val expectedInner = "${ctx.packageName}/${MainActivity::class.java.name}\$RideAutoAcceptService"
            val expectedShort = "${ctx.packageName}/.MainActivity\$RideAutoAcceptService"
            val enabledServices = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expectedInner, ignoreCase = true) ||
                    component.equals(expectedShort, ignoreCase = true) ||
                    component.contains("RideAutoAcceptService", ignoreCase = true)
                ) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun cleanRiderId(rawId: String): String {
        val digitsOnly = rawId.replace(Regex("[^0-9]"), "")
        return if (digitsOnly.length >= 10) digitsOnly.takeLast(10) else rawId.trim()
    }

    private fun createChatNotificationChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "csp_rider_chat",
                "Rider Chat Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a rider sends a message or photo"
            }
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun showRiderMessageNotification(ctx: Context, title: String, bodyText: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.Notification.Builder(ctx, "csp_rider_chat")
            } else {
                @Suppress("DEPRECATION")
                android.app.Notification.Builder(ctx)
            }
            val notif = builder
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(bodyText)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notif)
        } catch (_: Exception) {
        }
    }

    private fun startRiderMessageWatcher(ctx: Context) {
        val startTime = System.currentTimeMillis()
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("chats")
                .addChildEventListener(object : ChildEventListener {
                    override fun onChildAdded(riderSnap: DataSnapshot, previousChildName: String?) {
                        attachSingleRiderChatListener(ctx, riderSnap.key ?: return, startTime)
                    }
                    override fun onChildChanged(riderSnap: DataSnapshot, previousChildName: String?) {
                        attachSingleRiderChatListener(ctx, riderSnap.key ?: return, startTime)
                    }
                    override fun onChildRemoved(snapshot: DataSnapshot) {}
                    override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
        }
    }

    private fun attachSingleRiderChatListener(ctx: Context, riderId: String, startTime: Long) {
        try {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro")
                .child("chats")
                .child(riderId)
                .addChildEventListener(object : ChildEventListener {
                    override fun onChildAdded(msgSnap: DataSnapshot, previousChildName: String?) {
                        val key = msgSnap.key ?: return
                        if (key == lastNotifiedMsgKey) return
                        val sender = msgSnap.child("sender").getValue(String::class.java) ?: "Rider"
                        if (sender.startsWith("Admin", ignoreCase = true)) return
                        val msgTime = msgSnap.child("time").getValue(Long::class.java) ?: 0L
                        if (msgTime < startTime - 3000L) return

                        lastNotifiedMsgKey = key
                        val message = msgSnap.child("message").getValue(String::class.java).orEmpty()
                        val hasPhoto = !(msgSnap.child("photoB64").getValue(String::class.java).isNullOrBlank())
                        val preview = when {
                            message.isNotBlank() && hasPhoto -> "$message [Photo]"
                            hasPhoto -> "Photo / Screenshot bheja hai"
                            else -> message
                        }
                        showRiderMessageNotification(ctx, "Rider Message: $sender ($riderId)", preview)
                        Toast.makeText(ctx, "$sender: $preview", Toast.LENGTH_LONG).show()
                    }
                    override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onChildRemoved(snapshot: DataSnapshot) {}
                    override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
        }
    }

    private fun launchUpiAppIntent(ctx: Context, amountRs: Int, planLabel: String, riderId: String) {
        val safeAmt = amountRs.coerceAtLeast(1)
        val uriStr = "upi://pay?pa=${Uri.encode(sbiUpiId)}&pn=${Uri.encode(payeeName)}&tn=${Uri.encode("CSP $planLabel $riderId")}&am=$safeAmt&cu=INR"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr))
        try {
            ctx.startActivity(Intent.createChooser(intent, "Pay ₹$safeAmt via UPI App (PhonePe / GPay / Navi / SuperMoney)"))
        } catch (_: Exception) {
            Toast.makeText(ctx, "No UPI app found. Pay ₹$safeAmt to $sbiUpiId or scan QR.", Toast.LENGTH_LONG).show()
        }
    }

    private fun tr(en: String, hi: String, asText: String): String {
        return when (selectedLang) {
            "HI" -> hi
            "AS" -> asText
            else -> en
        }
    }

    private fun shouldShowUpdateOptionToRider(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val alreadyUpdated = currentAppVersionCode >= requiredMinVersionCode && !updateEnabledFlag
        if (alreadyUpdated) return false
        return isNewUpdateReadyNow(nowMillis)
    }

    private fun isNewUpdateReadyNow(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!updateEnabledFlag) return false
        if (updateReleasedAtMillis <= 0L) return false
        val requiredWaitMs = TimeUnit.HOURS.toMillis(updateDelayHours.coerceAtLeast(0L))
        return (nowMillis - updateReleasedAtMillis) >= requiredWaitMs
    }

    private fun getUpdateRemainingHoursText(nowMillis: Long = System.currentTimeMillis()): String {
        if (!updateEnabledFlag || updateReleasedAtMillis <= 0L) {
            return "App Not Updated"
        }
        val requiredWaitMs = TimeUnit.HOURS.toMillis(updateDelayHours.coerceAtLeast(0L))
        val elapsed = (nowMillis - updateReleasedAtMillis).coerceAtLeast(0L)
        val remMs = (requiredWaitMs - elapsed).coerceAtLeast(0L)
        val remHours = (remMs + TimeUnit.HOURS.toMillis(1) - 1L) / TimeUnit.HOURS.toMillis(1)
        return "App Not Updated (${remHours}h remaining)"
    }

    private fun handleRiderAppNewUpdateClick(ctx: Context, soundEnabled: Boolean) {
        if (!shouldShowUpdateOptionToRider()) {
            val statusMsg = getUpdateRemainingHoursText()
            Toast.makeText(ctx, "$statusMsg • आपका ऐप अपडेटेड है या नया अपडेट उपलब्ध नहीं है।", Toast.LENGTH_LONG).show()
            speakText(ctx, soundEnabled, "आपका ऐप पहले से अपडेट है।")
            return
        }
        showUpdateDownloadLinksDialog(ctx)
    }

    private fun showUpdateDownloadLinksDialog(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 20)
        }
        box.addView(TextView(ctx).apply {
            text = tr(
                "Choose Telegram or WhatsApp Group to download the update:",
                "अपडेट डाउनलोड करने के लिए Telegram या WhatsApp Group चुनें:",
                "আপডেট ডাউনলোড কৰিবলৈ Telegram বা WhatsApp Group বাছনি কৰক:"
            )
            textSize = 13f
            setPadding(0, 0, 0, 12)
        })
        box.addView(Button(ctx).apply {
            text = "✈️ Download via Telegram"
            setOnClickListener {
                val link = updateTelegramUrl.ifBlank { tgUrl }
                if (link.isNotBlank()) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid Telegram link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "Telegram link not set", Toast.LENGTH_SHORT).show()
                }
            }
        })
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        box.addView(Button(ctx).apply {
            text = "💬 Join WhatsApp Group & Download"
            setOnClickListener {
                if (updateWhatsappGroupUrl.isNotBlank()) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateWhatsappGroupUrl))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid WhatsApp Group link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "WhatsApp Group link not set", Toast.LENGTH_SHORT).show()
                }
            }
        })
        AlertDialog.Builder(ctx)
            .setTitle("⬆️ App Update")
            .setView(box)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun createSocialIconDrawable(platform: SocialPlatformIcon, sizePx: Int = 54): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val mainColor = Color.parseColor(platform.accentHex)
        val glowColor = Color.parseColor(platform.glowHex)

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.04f
        }
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.44f, circlePaint)
        canvas.drawCircle(s * 0.5f, s * 0.5f, s * 0.44f, ringPaint)

        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            textSize = s * 0.50f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        when (platform) {
            SocialPlatformIcon.FACEBOOK -> canvas.drawText("f", s * 0.52f, s * 0.68f, whitePaint)
            SocialPlatformIcon.WHATSAPP -> {
                val bubbleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = s * 0.065f
                }
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.24f, bubbleStroke)
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.08f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
            SocialPlatformIcon.TELEGRAM -> {
                val plane = Path().apply {
                    moveTo(s * 0.22f, s * 0.52f)
                    lineTo(s * 0.76f, s * 0.28f)
                    lineTo(s * 0.58f, s * 0.75f)
                    lineTo(s * 0.46f, s * 0.56f)
                    close()
                }
                canvas.drawPath(plane, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
            SocialPlatformIcon.YOUTUBE -> {
                val playTri = Path().apply {
                    moveTo(s * 0.38f, s * 0.30f)
                    lineTo(s * 0.70f, s * 0.50f)
                    lineTo(s * 0.38f, s * 0.70f)
                    close()
                }
                canvas.drawPath(playTri, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                })
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createGlowingFeatureDrawable(feature: GlowingFeatureIcon, sizePx: Int = 78): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val mainColor = Color.parseColor(feature.accentHex)
        val glowColor = Color.parseColor(feature.glowHex)

        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            alpha = 80
        }
        canvas.drawRoundRect(RectF(2f, 2f, s - 2f, s - 2f), s * 0.28f, s * 0.28f, auraPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181307") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.05f
        }
        canvas.drawRoundRect(RectF(6f, 6f, s - 6f, s - 6f), s * 0.24f, s * 0.24f, bodyPaint)
        canvas.drawRoundRect(RectF(6f, 6f, s - 6f, s - 6f), s * 0.24f, s * 0.24f, borderPaint)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.FILL
        }
        val brightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.FILL
        }
        val darkFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#120E05")
            style = Paint.Style.FILL
        }
        val strokeFg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = glowColor
            style = Paint.Style.STROKE
            strokeWidth = s * 0.048f
            strokeCap = Paint.Cap.ROUND
        }

        when (feature) {
            GlowingFeatureIcon.AI_HELP -> {
                canvas.drawCircle(s * 0.50f, s * 0.44f, s * 0.17f, fgPaint)
                canvas.drawCircle(s * 0.44f, s * 0.42f, s * 0.035f, darkFill)
                canvas.drawCircle(s * 0.56f, s * 0.42f, s * 0.035f, darkFill)
                canvas.drawLine(s * 0.50f, s * 0.20f, s * 0.50f, s * 0.27f, strokeFg)
                canvas.drawCircle(s * 0.50f, s * 0.18f, s * 0.045f, brightPaint)
                canvas.drawRoundRect(RectF(s * 0.30f, s * 0.64f, s * 0.70f, s * 0.76f), 8f, 8f, fgPaint)
            }
            GlowingFeatureIcon.OLA_RAPIDO -> {
                val bolt = Path().apply {
                    moveTo(s * 0.56f, s * 0.18f)
                    lineTo(s * 0.30f, s * 0.54f)
                    lineTo(s * 0.48f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.82f)
                    lineTo(s * 0.70f, s * 0.46f)
                    lineTo(s * 0.52f, s * 0.46f)
                    close()
                }
                canvas.drawPath(bolt, fgPaint)
            }
            GlowingFeatureIcon.SOUND_TTS -> {
                val speaker = Path().apply {
                    moveTo(s * 0.24f, s * 0.40f)
                    lineTo(s * 0.38f, s * 0.40f)
                    lineTo(s * 0.54f, s * 0.25f)
                    lineTo(s * 0.54f, s * 0.75f)
                    lineTo(s * 0.38f, s * 0.60f)
                    lineTo(s * 0.24f, s * 0.60f)
                    close()
                }
                canvas.drawPath(speaker, fgPaint)
                canvas.drawArc(RectF(s * 0.52f, s * 0.34f, s * 0.72f, s * 0.66f), -55f, 110f, false, strokeFg)
                canvas.drawArc(RectF(s * 0.58f, s * 0.25f, s * 0.82f, s * 0.75f), -55f, 110f, false, strokeFg)
            }
            GlowingFeatureIcon.AUTO_ACCEPT -> {
                canvas.drawCircle(s * 0.50f, s * 0.50f, s * 0.24f, fgPaint)
                val check = Path().apply {
                    moveTo(s * 0.38f, s * 0.51f)
                    lineTo(s * 0.47f, s * 0.61f)
                    lineTo(s * 0.64f, s * 0.40f)
                }
                val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#120E05")
                    style = Paint.Style.STROKE
                    strokeWidth = s * 0.06f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                canvas.drawPath(check, checkPaint)
            }
            GlowingFeatureIcon.SCREENSHOT -> {
                canvas.drawRoundRect(RectF(s * 0.22f, s * 0.32f, s * 0.78f, s * 0.72f), 10f, 10f, fgPaint)
                canvas.drawRoundRect(RectF(s * 0.36f, s * 0.22f, s * 0.64f, s * 0.34f), 6f, 6f, brightPaint)
                canvas.drawCircle(s * 0.50f, s * 0.52f, s * 0.13f, darkFill)
                canvas.drawCircle(s * 0.50f, s * 0.52f, s * 0.06f, brightPaint)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createVehicleIconDrawable(category: VehicleCategory, sizePx: Int = 116): Drawable {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val tint = Color.parseColor(category.accentHex)
        val s = sizePx.toFloat()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181307") }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = s * 0.045f
        }
        canvas.drawRoundRect(RectF(4f, 4f, s - 4f, s - 4f), s * 0.24f, s * 0.24f, bgPaint)
        canvas.drawRoundRect(RectF(4f, 4f, s - 4f, s - 4f), s * 0.24f, s * 0.24f, ringPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.FILL
        }
        val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val darkFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#120E05")
            style = Paint.Style.FILL
        }
        val tireStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FEF08A")
            style = Paint.Style.STROKE
            strokeWidth = s * 0.055f
        }
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FACC15")
            style = Paint.Style.FILL
        }
        val redFuelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EF4444")
            style = Paint.Style.FILL
        }

        when (category) {
            VehicleCategory.BIKE -> {
                canvas.drawCircle(s * 0.25f, s * 0.69f, s * 0.14f, tireStroke)
                canvas.drawCircle(s * 0.75f, s * 0.69f, s * 0.14f, tireStroke)
                canvas.drawCircle(s * 0.25f, s * 0.69f, s * 0.04f, bodyPaint)
                canvas.drawCircle(s * 0.75f, s * 0.69f, s * 0.04f, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.34f, s * 0.56f, s * 0.62f, s * 0.67f), 6f, 6f, whiteFill)
                val tankSeat = Path().apply {
                    moveTo(s * 0.24f, s * 0.48f)
                    lineTo(s * 0.44f, s * 0.48f)
                    quadTo(s * 0.55f, s * 0.37f, s * 0.66f, s * 0.43f)
                    lineTo(s * 0.63f, s * 0.54f)
                    lineTo(s * 0.28f, s * 0.54f)
                    close()
                }
                canvas.drawPath(tankSeat, bodyPaint)
                val fork = Path().apply {
                    moveTo(s * 0.63f, s * 0.33f)
                    lineTo(s * 0.75f, s * 0.69f)
                    moveTo(s * 0.58f, s * 0.31f)
                    lineTo(s * 0.70f, s * 0.34f)
                }
                canvas.drawPath(fork, tireStroke)
                canvas.drawCircle(s * 0.73f, s * 0.41f, s * 0.045f, goldPaint)
            }
            VehicleCategory.AUTO -> {
                canvas.drawCircle(s * 0.27f, s * 0.72f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.73f, s * 0.72f, s * 0.11f, tireStroke)
                val canopy = Path().apply {
                    moveTo(s * 0.20f, s * 0.66f)
                    lineTo(s * 0.22f, s * 0.28f)
                    quadTo(s * 0.58f, s * 0.22f, s * 0.78f, s * 0.46f)
                    lineTo(s * 0.82f, s * 0.66f)
                    close()
                }
                canvas.drawPath(canopy, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.28f, s * 0.34f, s * 0.55f, s * 0.50f), 6f, 6f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.59f, s * 0.36f, s * 0.72f, s * 0.50f), 6f, 6f, whiteFill)
                canvas.drawCircle(s * 0.81f, s * 0.55f, s * 0.04f, whiteFill)
            }
            VehicleCategory.CAB, VehicleCategory.GO_GO -> {
                canvas.drawRoundRect(RectF(s * 0.41f, s * 0.22f, s * 0.59f, s * 0.29f), 4f, 4f, goldPaint)
                val roof = Path().apply {
                    moveTo(s * 0.27f, s * 0.47f)
                    lineTo(s * 0.36f, s * 0.30f)
                    lineTo(s * 0.64f, s * 0.30f)
                    lineTo(s * 0.73f, s * 0.47f)
                    close()
                }
                canvas.drawPath(roof, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.37f, s * 0.34f, s * 0.63f, s * 0.45f), 4f, 4f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.15f, s * 0.46f, s * 0.85f, s * 0.67f), 10f, 10f, bodyPaint)
                canvas.drawCircle(s * 0.28f, s * 0.70f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.72f, s * 0.70f, s * 0.11f, tireStroke)
                canvas.drawCircle(s * 0.80f, s * 0.54f, s * 0.035f, whiteFill)
            }
            VehicleCategory.E_RICKSHAW -> {
                canvas.drawRoundRect(RectF(s * 0.22f, s * 0.18f, s * 0.78f, s * 0.26f), 8f, 8f, bodyPaint)
                canvas.drawLine(s * 0.26f, s * 0.25f, s * 0.24f, s * 0.52f, tireStroke)
                canvas.drawLine(s * 0.74f, s * 0.25f, s * 0.76f, s * 0.52f, tireStroke)
                canvas.drawRoundRect(RectF(s * 0.31f, s * 0.28f, s * 0.69f, s * 0.43f), 6f, 6f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.34f, s * 0.30f, s * 0.66f, s * 0.41f), 4f, 4f, darkFill)
                canvas.drawRoundRect(RectF(s * 0.23f, s * 0.50f, s * 0.77f, s * 0.70f), 8f, 8f, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.21f, s * 0.66f, s * 0.29f, s * 0.81f), 4f, 4f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.71f, s * 0.66f, s * 0.79f, s * 0.81f), 4f, 4f, whiteFill)
                canvas.drawRoundRect(RectF(s * 0.45f, s * 0.63f, s * 0.55f, s * 0.84f), 5f, 5f, whiteFill)
                canvas.drawCircle(s * 0.50f, s * 0.52f, s * 0.055f, goldPaint)
            }
            VehicleCategory.EV_SCOOTY -> {
                canvas.drawLine(s * 0.34f, s * 0.29f, s * 0.27f, s * 0.21f, tireStroke)
                canvas.drawLine(s * 0.66f, s * 0.29f, s * 0.73f, s * 0.21f, tireStroke)
                canvas.drawOval(RectF(s * 0.21f, s * 0.17f, s * 0.32f, s * 0.24f), bodyPaint)
                canvas.drawOval(RectF(s * 0.68f, s * 0.17f, s * 0.79f, s * 0.24f), bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.30f, s * 0.27f, s * 0.70f, s * 0.36f), 10f, 10f, bodyPaint)
                canvas.drawOval(RectF(s * 0.43f, s * 0.28f, s * 0.57f, s * 0.35f), whiteFill)
                val apron = Path().apply {
                    moveTo(s * 0.35f, s * 0.38f)
                    lineTo(s * 0.65f, s * 0.38f)
                    lineTo(s * 0.60f, s * 0.66f)
                    lineTo(s * 0.40f, s * 0.66f)
                    close()
                }
                canvas.drawPath(apron, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.45f, s * 0.63f, s * 0.55f, s * 0.84f), 6f, 6f, whiteFill)
            }
            VehicleCategory.SCOOTY -> {
                canvas.drawCircle(s * 0.26f, s * 0.71f, s * 0.12f, tireStroke)
                canvas.drawCircle(s * 0.74f, s * 0.71f, s * 0.12f, tireStroke)
                val rearBody = Path().apply {
                    moveTo(s * 0.18f, s * 0.54f)
                    quadTo(s * 0.32f, s * 0.43f, s * 0.48f, s * 0.48f)
                    lineTo(s * 0.48f, s * 0.64f)
                    lineTo(s * 0.22f, s * 0.64f)
                    close()
                }
                canvas.drawPath(rearBody, bodyPaint)
                canvas.drawRoundRect(RectF(s * 0.44f, s * 0.60f, s * 0.64f, s * 0.66f), 4f, 4f, whiteFill)
                val frontShield = Path().apply {
                    moveTo(s * 0.60f, s * 0.34f)
                    lineTo(s * 0.70f, s * 0.36f)
                    lineTo(s * 0.74f, s * 0.64f)
                    lineTo(s * 0.62f, s * 0.64f)
                    close()
                }
                canvas.drawPath(frontShield, bodyPaint)
                canvas.drawCircle(s * 0.69f, s * 0.34f, s * 0.045f, goldPaint)
                canvas.drawCircle(s * 0.33f, s * 0.55f, s * 0.045f, redFuelPaint)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun speakSwitchState(ctx: Context, soundEnabled: Boolean, featureName: String, isOn: Boolean) {
        if (!soundEnabled) return
        val stateWord = if (isOn) {
            tr("is on", "चालू है", "চালু হৈছে")
        } else {
            tr("is off", "बंद है", "বন্ধ হৈছে")
        }
        speakText(ctx, true, "$featureName $stateWord")
    }

    private fun getAiQuestionsRemainingToday(ctx: Context, riderId: String): Int {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val windowStart = prefs.getLong("ai_q_window_$riderId", 0L)
        val used = prefs.getInt("ai_q_used_$riderId", 0)
        if (windowStart == 0L || (now - windowStart) >= TimeUnit.HOURS.toMillis(24)) {
            return 3
        }
        return (3 - used).coerceIn(0, 3)
    }

    private fun consumeOneAiQuestion(ctx: Context, riderId: String): Int {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val windowStart = prefs.getLong("ai_q_window_$riderId", 0L)
        val expired = windowStart == 0L || (now - windowStart) >= TimeUnit.HOURS.toMillis(24)
        val newWindow = if (expired) now else windowStart
        val newUsed = if (expired) 1 else (prefs.getInt("ai_q_used_$riderId", 0) + 1)
        prefs.edit()
            .putLong("ai_q_window_$riderId", newWindow)
            .putInt("ai_q_used_$riderId", newUsed)
            .apply()
        return (3 - newUsed).coerceIn(0, 3)
    }

    private fun answerRiderHindiQuestion(spokenRaw: String): String {
        val q = spokenRaw.trim().lowercase(Locale("hi", "IN"))
        return when {
            q.contains("पिकअप") || q.contains("pickup") || q.contains("ड्रॉप") || q.contains("drop") ||
                q.contains("किराया") || q.contains("फेयर") || q.contains("fare") || q.contains("अमाउंट") || q.contains("ऑफ") ->
                "पिकअप, ड्रॉप और किराया तीनों ऑफ रहने और ऑटो क्लिकर ऑन रहने पर दूरी या किराए की कोई रोक नहीं लगती। जब कोई नियम ऑन रहता है, तो उसी तय सीमा के अनुसार नियम काम करता है।"
            q.contains("इंजन") || q.contains("engine") || q.contains("लोकेशन") || q.contains("gps") || q.contains("location") ->
                "ऊपर दाएँ कोने के तीन डॉट मेनू से एक्टिवेट इंजन दबाएं, और फ़ोन में लोकेशन व जीपीएस चालू रखें। इससे आपकी लाइव लोकेशन अपडेट होती है।"
            q.contains("स्क्रीनशॉट") || q.contains("screenshot") || q.contains("गैलरी") || q.contains("gallery") ||
                q.contains("एक्सेसिबिलिटी") || q.contains("accessibility") ->
                "फ़ोन की एक्सेसिबिलिटी में Downloaded apps के अंदर Captain Smart Pro ऑन रखना ज़रूरी है ताकि ऑटो क्लिकर काम कर सके।"
            q.contains("बैटरी") || q.contains("battery") ->
                "बैटरी सेटिंग्स में ऐप को No restrictions पर रखें और कम बैटरी होने पर समय पर चार्ज करें।"
            q.contains("पार्सल") || q.contains("parcel") ->
                "पार्सल बटन ऑन रखने पर केवल पार्सल मोड सक्रिय रहता है, और सामान्य काम के लिए आप इसे ऑफ रख सकते हैं।"
            else ->
                "आपका सवाल सुना गया। ऊपर तीन डॉट मेनू से इंजन एक्टिव करें, Downloaded apps में Accessibility ऑन रखें और बैटरी परमिशन दें।"
        }
    }

    private fun showMicPermissionOnDialog(ctx: Context, onRetry: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("🎙️ Turn ON Mic Permission", "🎙️ माइक (Mic) अनुमति चालू करें", "🎙️ মাইক (Mic) অনুমতি অন কৰক"))
            .setMessage(
                tr(
                    "To ask questions by voice, please turn ON Microphone permission.",
                    "आवाज़ से सवाल पूछने के लिए माइक (Microphone) की अनुमति चालू करें।",
                    "মাত দি প্ৰশ্ন সুধিবলৈ মাইক (Microphone) অনুমতি অন কৰক।"
                )
            )
            .setPositiveButton(tr("🎙️ Allow Mic Now", "🎙️ अभी माइक ऑन करें", "🎙️ এতিয়া মাইক অন কৰক")) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pendingAiVoiceStart = onRetry
                    requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
                }
            }
            .setNeutralButton(tr("⚙️ Open App Settings", "⚙️ सेटिंग्स से ऑन करें", "⚙️ এপ ছেটিংছ খোলক")) { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${ctx.packageName}")
                    }
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun handleAiVoiceHelpClick(
        ctx: Context,
        riderId: String,
        aiSwitchOn: Boolean,
        soundEnabled: Boolean,
        onQuotaChanged: () -> Unit
    ) {
        if (!aiSwitchOn) {
            speakText(
                ctx,
                soundEnabled,
                tr("AI Help is off. Turn on AI Help switch first.", "AI हेल्प बंद है। पहले AI हेल्प स्विच चालू करें।", "AI সহায় বন্ধ আছে। প্ৰথমে AI সহায় চুইচ অন কৰক।")
            )
            Toast.makeText(
                ctx,
                tr("Turn ON AI Help switch first", "पहले AI Help स्विच चालू करें", "প্ৰথমে AI Help চুইচ অন কৰক"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val remaining = getAiQuestionsRemainingToday(ctx, riderId)
        if (remaining <= 0) {
            speakText(ctx, true, "आपका आज का तीन सवाल पूरा हुआ। आप कल से फिर से ट्राई करिए।")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0
        ) {
            pendingAiVoiceStart = { handleAiVoiceHelpClick(ctx, riderId, aiSwitchOn, soundEnabled, onQuotaChanged) }
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), reqAudioPerm)
            return
        }

        speakText(
            ctx,
            true,
            "कैप्टन स्मार्ट प्रो में आपको मैं किस तरह से मदद कर सकता हूं?",
            onDone = { startSilentHindiVoiceListener(ctx, riderId, aiSwitchOn, soundEnabled, onQuotaChanged) }
        )
    }

    private fun startSilentHindiVoiceListener(
        ctx: Context,
        riderId: String,
        aiSwitchOn: Boolean,
        soundEnabled: Boolean,
        onQuotaChanged: () -> Unit
    ) {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                speakText(ctx, true, "आपके फ़ोन में वॉइस पहचान सेवा उपलब्ध नहीं है।")
                return
            }
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        showMicPermissionOnDialog(ctx) {
                            handleAiVoiceHelpClick(ctx, riderId, aiSwitchOn, soundEnabled, onQuotaChanged)
                        }
                    } else {
                        speakText(ctx, true, "आवाज़ साफ़ सुनाई नहीं दी, कृपया फिर से दबाकर बोलें।")
                    }
                }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isEmpty()) {
                        speakText(ctx, true, "कृपया अपना सवाल फिर से बोलें।")
                        return
                    }
                    consumeOneAiQuestion(ctx, riderId)
                    onQuotaChanged()
                    val reply = answerRiderHindiQuestion(spoken)
                    speakText(ctx, true, reply)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (_: Exception) {
            showMicPermissionOnDialog(ctx) {
                handleAiVoiceHelpClick(ctx, riderId, aiSwitchOn, soundEnabled, onQuotaChanged)
            }
        }
    }

    private fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).size
    }

    private fun computeRemainingDays(
        trialStart: Long,
        activeUntil: Long,
        customTrialDays: Long?,
        nowMillis: Long
    ): Long {
        val effectiveTrialDays = (customTrialDays ?: configurableTrialDays).coerceAtLeast(0L)
        val trialEnd = if (trialStart > 0L) trialStart + TimeUnit.DAYS.toMillis(effectiveTrialDays) else 0L
        val validUntil = maxOf(activeUntil, trialEnd)
        if (validUntil <= nowMillis) return 0L
        val diffMillis = validUntil - nowMillis
        val dayMs = TimeUnit.DAYS.toMillis(1)
        return (diffMillis + dayMs - 1L) / dayMs
    }

    private fun shouldAcceptOrderDirectly(pickupOn: Boolean, dropOn: Boolean, fareOn: Boolean): Boolean {
        return !pickupOn && !dropOn && !fareOn
    }

    @Suppress("DEPRECATION")
    private fun isLocationMocked(loc: Location): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                loc.isMock
            } else {
                loc.isFromMockProvider
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasRiderLocationPermission(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == 0 ||
                ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == 0
        } else {
            true
        }
    }

    private fun isDeviceLocationEnabled(ctx: Context): Boolean {
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun requireLocationAndGpsForEngine(ctx: Context, onReady: () -> Unit) {
        if (!hasRiderLocationPermission(ctx)) {
            pendingEngineActivateCallback = onReady
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                requestPermissions(
                    arrayOf(
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                    ),
                    reqEngineLocationPerm
                )
            } else {
                showPermissionRequiredGateDialog(ctx, onReady)
            }
            return
        }

        if (!isDeviceLocationEnabled(ctx)) {
            showDeviceGpsSettingsDialog(ctx)
            return
        }

        registerLocationUpdates(ctx)
        onReady()
    }

    private fun showDeviceGpsSettingsDialog(ctx: Context) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("📡 Phone GPS / Location is OFF", "📡 फ़ोन का GPS / Location बंद है", "📡 ফোনৰ GPS / Location বন্ধ আছে"))
            .setMessage(
                tr(
                    "Phone Location (GPS) must be turned ON to activate the engine.",
                    "इंजन चालू करने के लिए फ़ोन की Location (GPS) चालू करना अनिवार्य है।",
                    "ইঞ্জিন চালু কৰিবলৈ ফোনৰ Location (GPS) অন কৰাটো বাধ্যতামূলক।"
                )
            )
            .setCancelable(false)
            .setPositiveButton(tr("Open Location Settings", "Location सेटिंग खोलें", "Location ছেটিং খোলক")) { _, _ ->
                try {
                    ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Cancel", "बंद रखें", "বন্ধ ৰাখক"), null)
            .show()
    }

    private fun showPermissionRequiredGateDialog(ctx: Context, onRetryGranted: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle(tr("📍 Location Permission Required", "📍 लोकेशन परमिशन ज़रूरी है", "📍 লোকেচন অনুমতি প্ৰয়োজন"))
            .setMessage(
                tr(
                    "Engine cannot start without Location permission. Please allow Location permission.",
                    "लोकेशन परमिशन दिए बिना इंजन चालू नहीं होगा। कृपया परमिशन दें।",
                    "লোকেচন অনুমতি নিদিয়াকৈ ইঞ্জিন চালু নহয়। অনুগ্ৰহ কৰি অনুমতি দিয়ক।"
                )
            )
            .setCancelable(false)
            .setPositiveButton(tr("Allow Permission", "परमिशन दें", "অনুমতি দিয়ক")) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pendingEngineActivateCallback = onRetryGranted
                    requestPermissions(
                        arrayOf(
                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION
                        ),
                        reqEngineLocationPerm
                    )
                }
            }
            .setNeutralButton(tr("App Settings", "सेटिंग्स खोलें", "এপ ছেটিংছ")) { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${ctx.packageName}")
                    }
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            .setNegativeButton(tr("Keep Off", "बंद रखें", "বন্ধ ৰাখক")) { _, _ ->
                pendingEngineActivateCallback = null
            }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == reqEngineLocationPerm) {
            val callback = pendingEngineActivateCallback
            pendingEngineActivateCallback = null
            if (hasRiderLocationPermission(this)) {
                if (!isDeviceLocationEnabled(this)) {
                    showDeviceGpsSettingsDialog(this)
                } else {
                    registerLocationUpdates(this)
                    callback?.invoke()
                }
            } else {
                showPermissionRequiredGateDialog(this) {
                    callback?.invoke()
                }
            }
        } else if (requestCode == reqAudioPerm) {
            val aiCb = pendingAiVoiceStart
            pendingAiVoiceStart = null
            if (grantResults.isNotEmpty() && grantResults[0] == 0) {
                aiCb?.invoke()
            } else {
                showMicPermissionOnDialog(this) {
                    aiCb?.invoke()
                }
            }
        }
    }

    private fun startLocationLoop(
        riderId: String,
        riderName: String,
        vehicleKey: String?,
        photoB64: String,
        hardwareId: String
    ) {
        activeLocationRiderId = riderId
        activeLocationRiderName = riderName
        activeLocationVehicleKey = vehicleKey
        activeLocationPhotoB64 = photoB64
        activeLocationHardwareId = hardwareId
        if (hasRiderLocationPermission(this) && isDeviceLocationEnabled(this)) {
            isLocationLoopRunning = true
            registerLocationUpdates(this)
            locationHandler.removeCallbacks(locationRunnable)
            locationHandler.post(locationRunnable)
        }
    }

    private fun stopLocationLoop() {
        isLocationLoopRunning = false
        locationHandler.removeCallbacks(locationRunnable)
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(gpsListener)
        } catch (_: Exception) {
        }
    }

    private fun registerLocationUpdates(ctx: Context) {
        try {
            if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                try {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4_000L, 2f, gpsListener, Looper.getMainLooper())
                    val gpsLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    if (gpsLoc != null && !isLocationMocked(gpsLoc) && (gpsLoc.latitude != 0.0 || gpsLoc.longitude != 0.0)) {
                        latestLat = gpsLoc.latitude
                        latestLng = gpsLoc.longitude
                        lastLocationFixTime = System.currentTimeMillis()
                    }
                } catch (_: Exception) {
                }
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                try {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 6_000L, 5f, gpsListener, Looper.getMainLooper())
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun pushRiderLiveLocation(
        ctx: Context,
        riderId: String,
        riderName: String,
        vehicleKey: String?,
        photoB64: String,
        hardwareId: String
    ) {
        if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return
        val nowMillis = System.currentTimeMillis()
        val coords = readCurrentLocation(ctx)
        val cleanVehicle = VehicleCategory.fromKey(vehicleKey)?.key ?: "bike"
        try {
            val rootRef = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            val riderMap = mutableMapOf<String, Any>(
                "riderId" to riderId,
                "fullName" to riderName,
                "mobile" to riderId,
                "vehicleType" to cleanVehicle,
                "hardwareId" to hardwareId,
                "photoB64" to photoB64,
                "online" to true,
                "liveLocationOn" to true,
                "movementStatus" to lastMovementText,
                "isSharingLocation" to (coords != null),
                "lastSeen" to nowMillis
            )
            if (coords != null) {
                riderMap["lat"] = coords.first
                riderMap["lng"] = coords.second
                riderMap["lastLat"] = coords.first
                riderMap["lastLng"] = coords.second
                riderMap["locationUpdatedAt"] = nowMillis
            }
            rootRef.child("riders").child(riderId).updateChildren(riderMap)
        } catch (_: Exception) {
        }
    }

    private fun readCurrentLocation(ctx: Context): Pair<Double, Double>? {
        if (!hasRiderLocationPermission(ctx) || !isDeviceLocationEnabled(ctx)) return null
        return try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val now = System.currentTimeMillis()
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                try {
                    val gpsLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    val isFreshGps = gpsLoc != null && (now - gpsLoc.time) <= TimeUnit.MINUTES.toMillis(5)
                    if (gpsLoc != null && isFreshGps && !isLocationMocked(gpsLoc) && (gpsLoc.latitude != 0.0 || gpsLoc.longitude != 0.0)) {
                        latestLat = gpsLoc.latitude
                        latestLng = gpsLoc.longitude
                        lastLocationFixTime = now
                        return Pair(gpsLoc.latitude, gpsLoc.longitude)
                    }
                } catch (_: Exception) {
                }
            }
            val cachedLat = latestLat
            val cachedLng = latestLng
            if (cachedLat != null && cachedLng != null && (cachedLat != 0.0 || cachedLng != 0.0)) {
                Pair(cachedLat, cachedLng)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatLastSyncAge(nowMillis: Long): String {
        if (lastLocationFixTime <= 0L) {
            return tr("GPS: Waiting", "GPS: प्रतीक्षा में", "GPS: অপেক্ষাৰত")
        }
        val sec = ((nowMillis - lastLocationFixTime) / 1000L).coerceAtLeast(0L)
        return when {
            sec < 60L -> tr("GPS: ${sec}s ago", "GPS: ${sec} सेकंड पहले", "GPS: ${sec} ছেকেণ্ড পূৰ্বে")
            else -> tr("GPS: ${sec / 60L}m ago", "GPS: ${sec / 60L} मिनट पहले", "GPS: ${sec / 60L} মিনিট পূৰ্বে")
        }
    }

    private fun shareRiderLiveLocationWithFamily(ctx: Context, riderName: String, riderId: String) {
        if (!hasRiderLocationPermission(ctx)) {
            Toast.makeText(
                ctx,
                tr("Please allow Location permission first", "कृपया पहले लोकेशन परमिशन दें", "অনুগ্ৰহ কৰি প্ৰথমে লোকেচন অনুমতি দিয়ক"),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (!isDeviceLocationEnabled(ctx)) {
            showDeviceGpsSettingsDialog(ctx)
            return
        }
        registerLocationUpdates(ctx)
        val coords = readCurrentLocation(ctx)
        if (coords == null) {
            Toast.makeText(
                ctx,
                tr(
                    "Waiting for GPS signal... Keep GPS ON and try again in a few seconds.",
                    "GPS सिग्नल मिल रहा है... GPS चालू रखें और कुछ सेकंड में फिर दबाएं।",
                    "GPS সংকেত পোৱা হৈছে... GPS অন ৰাখক আৰু কেইছেকেণ্ডমান পাছত পুনৰ টিপক।"
                ),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val mapsLink = "https://maps.google.com/?q=${coords.first},${coords.second}"
        val shareBody = tr(
            "📍 Live Location of $riderName ($riderId)\nStatus: $lastMovementText\nMap: $mapsLink",
            "📍 $riderName ($riderId) की लाइव लोकेशन\nस्थिति: $lastMovementText\nमैप लिंक: $mapsLink",
            "📍 $riderName ($riderId) ৰ লাইভ লোকেচন\nঅৱস্থা: $lastMovementText\nমেপ লিংক: $mapsLink"
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Live Location - $riderName")
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        try {
            ctx.startActivity(
                Intent.createChooser(
                    shareIntent,
                    tr("Share Live Location via", "लाइव लोकेशन शेयर करें", "লাইভ লোকেচন শ্বেয়াৰ কৰক")
                )
            )
        } catch (_: Exception) {
            Toast.makeText(ctx, mapsLink, Toast.LENGTH_LONG).show()
        }
    }

    private fun deleteRiderFromAdmin(ctx: Context, targetRiderId: String, onDone: () -> Unit) {
        val cleanId = cleanRiderId(targetRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        prefs.edit()
            .remove("trial_start_$cleanId")
            .remove("active_until_$cleanId")
            .remove("blocked_$cleanId")
            .remove("local_chat_$cleanId")
            .apply()
        if (cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "") == cleanId) {
            prefs.edit()
                .remove("rider_full_name")
                .remove("rider_mobile_id")
                .remove("rider_vehicle_type")
                .remove("rider_photo_b64")
                .apply()
        }
        try {
            val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            root.child("riders").child(cleanId).removeValue()
            root.child("payment_requests").child(cleanId).removeValue()
        } catch (_: Exception) {
        }
        Toast.makeText(
            ctx,
            "Rider $cleanId deleted. Can create fresh account with same number.",
            Toast.LENGTH_LONG
        ).show()
        onDone()
    }

    private fun resetLocalLoginForFreshAccount(ctx: Context, hardwareId: String) {
        stopLocationLoop()
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val prevRiderId = cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "")
        prefs.edit()
            .remove("rider_full_name")
            .remove("rider_mobile_id")
            .remove("rider_vehicle_type")
            .remove("rider_photo_b64")
            .remove("total_rides")
            .remove("total_earnings")
            .remove("total_distance")
            .apply()
        if (prevRiderId.isNotEmpty()) {
            prefs.edit()
                .remove("trial_start_$prevRiderId")
                .remove("active_until_$prevRiderId")
                .remove("blocked_$prevRiderId")
                .remove("local_chat_$prevRiderId")
                .apply()
        }
        Toast.makeText(
            ctx,
            tr("Previous login cleared for fresh account", "पुराना लॉगिन हटाया गया, नया अकाउंट बनाएं", "পুৰণি লগইন আঁতৰোৱা হ'ল, নতুন একাউণ্ট বনাওক"),
            Toast.LENGTH_LONG
        ).show()
        showRiderRegistrationScreen(ctx, hardwareId, "", "", "", "")
    }

    private fun openAccessibilityScreen(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(ctx, "Open Phone Settings > Accessibility > Downloaded apps", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyTtsLanguageAndSoftVoice() {
        val engine = tts ?: return
        val targetLocale = when (selectedLang) {
            "HI" -> Locale("hi", "IN")
            "AS" -> Locale("as", "IN")
            else -> Locale.US
        }
        val res = engine.setLanguage(targetLocale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = if (selectedLang == "AS") Locale("hi", "IN") else Locale.US
        }
        engine.setPitch(1.06f)
        engine.setSpeechRate(0.75f)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val voices = engine.voices
                if (voices != null) {
                    val softVoice = voices.firstOrNull { v ->
                        val n = v.name.lowercase(Locale.US)
                        val langMatch = v.locale.language == targetLocale.language || v.locale.language == "hi" || v.locale.language == "en"
                        langMatch && (n.contains("female") || n.contains("wavenet-a") || n.contains("wavenet-c") || n.contains("wavenet-e") || n.contains("sfg"))
                    }
                    if (softVoice != null) {
                        engine.voice = softVoice
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun openLanguageSelectionDialog(ctx: Context, onSelected: () -> Unit) {
        val options = arrayOf(
            "English",
            "हिन्दी (Hindi)",
            "অসমীয়া (Assamese)"
        )
        val codes = arrayOf("EN", "HI", "AS")
        val currentIdx = codes.indexOf(selectedLang).coerceAtLeast(0)

        AlertDialog.Builder(ctx)
            .setTitle(tr("🌐 Select Language", "🌐 भाषा चुनें", "🌐 ভাষা বাছনি কৰক"))
            .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                val chosen = codes.getOrElse(which) { "HI" }
                selectedLang = chosen
                applyTtsLanguageAndSoftVoice()
                ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                    .edit()
                    .putString("app_lang", selectedLang)
                    .apply()
                val msg = when (selectedLang) {
                    "HI" -> "हिन्दी भाषा चुनी गई है"
                    "AS" -> "অসমীয়া ভাষা বাছনি কৰা হৈছে"
                    else -> "English language selected"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                speakText(ctx, true, msg)
                dialog.dismiss()
                onSelected()
            }
            .setNegativeButton(tr("Cancel", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun buildAboutBodyText(): String {
        if (customAboutText.isNotBlank()) return customAboutText
        return tr(
            en = """
Captain Smart Pro — Companion for Every Rider

1. Rules, Monitor & Game / Multi-Tap Mode
• Open Settings > Accessibility > Downloaded apps > Captain Smart Pro and turn it ON.
• Set Pickup (Km), Drop (Km), Fare (₹), and Parcel mode cleanly, or use Game / Single-Tap mode with Pickup, Drop, and Fare OFF while display is ON.

2. Battery & GPS Settings
• Keep Phone Location (GPS) ON and set Battery Saver to No Restrictions so background service never stops.
            """.trimIndent(),
            hi = """
Captain Smart Pro — राइडर भाइयों का अपना साथी

1. नियम, मॉनिटर और Game / Multi-Tap मोड
• फ़ोन की Settings > Accessibility > Downloaded apps > Captain Smart Pro को ON करें।
• Pickup (Km), Drop (Km), Fare (₹) और Parcel मोड साफ़ रखें, या किसी गेम/गैलरी पर तय पॉइंट टैप के लिए Game / Single-Tap मोड इस्तेमाल करें (डिस्प्ले चालू रखते हुए)।

2. बैटरी और GPS सेटिंग्स
• फ़ोन में Location (GPS) चालू रखें और बैटरी सेटिंग्स में ऐप को No Restrictions पर रखें ताकि बैकग्राउंड में सर्विस न रुके।
            """.trimIndent(),
            asText = """
Captain Smart Pro — ৰাইডাৰ ভাইসকলৰ আপোন সংগী

১. নিয়ম, মনিটৰ আৰু Game / Multi-Tap মোড
• ফোনৰ Settings > Accessibility > Downloaded apps > Captain Smart Pro অন কৰক।
• Pickup, Drop আৰু Fare বন্ধ ৰাখি Game / Single-Tap মোড ব্যৱহাৰ কৰক।
            """.trimIndent()
        )
    }

    private fun openAdminAboutEditorDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 20, 28, 16)
        }
        box.addView(TextView(ctx).apply {
            text = "जो भी यहाँ लिखकर सेव करेंगे, राइडर्स को About सेक्शन में वही दिखेगा:"
            textSize = 12f
            setPadding(0, 0, 0, 8)
        })
        val aboutEt = EditText(ctx).apply {
            setText(buildAboutBodyText())
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(aboutEt)

        AlertDialog.Builder(ctx)
            .setTitle("✏️ Edit About Section (For Riders)")
            .setView(box)
            .setPositiveButton("Save About") { _, _ ->
                val newAbout = aboutEt.text.toString().trim()
                customAboutText = newAbout
                prefs.edit().putString("custom_about_text", newAbout).apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .child("aboutText")
                        .setValue(newAbout)
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "About text updated for riders", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openAboutSectionDialog(ctx: Context) {
        val aboutText = buildAboutBodyText()
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(20, 14, 20, 24)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topHeader = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }
        val titleTv = TextView(ctx).apply {
            text = tr("ℹ️ About Captain Smart Pro", "ℹ️ Captain Smart Pro के बारे में", "ℹ️ Captain Smart Pro ৰ বিষয়ে")
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val topRightPlayBtn = Button(ctx).apply {
            text = tr("▶ Play", "▶ सुनें", "▶ শুনক")
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            background = make3dPill(accentGold, Color.parseColor("#FEF08A"), 12f)
            setPadding(16, 8, 16, 8)
            setOnClickListener {
                applyTtsLanguageAndSoftVoice()
                speakText(ctx, true, aboutText)
            }
        }
        topHeader.addView(titleTv)
        topHeader.addView(topRightPlayBtn)
        col.addView(topHeader)

        val bodyCard = makeCard(ctx, cardDark, borderSlate)
        bodyCard.addView(TextView(ctx).apply {
            text = aboutText
            textSize = 13f
            setTextColor(textWhite)
            setLineSpacing(6f, 1.15f)
        })
        col.addView(bodyCard)
        scroll.addView(col)

        AlertDialog.Builder(ctx)
            .setView(scroll)
            .setOnDismissListener {
                try { tts?.stop() } catch (_: Exception) {}
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun pickPhotoFromGallery(ctx: Context, onBase64Ready: (String) -> Unit) {
        pendingPhotoCallback = onBase64Ready
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        try {
            startActivityForResult(intent, reqPickImage)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Gallery not available", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val callback = pendingPhotoCallback
        pendingPhotoCallback = null
        if (requestCode == reqPickImage && resultCode == RESULT_OK && data?.data != null && callback != null) {
            try {
                val inputStream = contentResolver.openInputStream(data.data!!)
                val original = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                if (original != null) {
                    val maxDim = 1280
                    val ratio = minOf(
                        maxDim.toFloat() / original.width.coerceAtLeast(1),
                        maxDim.toFloat() / original.height.coerceAtLeast(1),
                        1f
                    )
                    val w = (original.width * ratio).toInt().coerceAtLeast(1)
                    val h = (original.height * ratio).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(original, w, h, true)
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                    val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    callback(encoded)
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Could not read photo", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun decodeBase64Bitmap(base64Str: String): Bitmap? {
        if (base64Str.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64Str, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveBitmapToGallery(ctx: Context, bmp: Bitmap, prefix: String): Boolean {
        return try {
            val fileName = "${prefix}_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CaptainSmartPro")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                ctx.contentResolver.update(uri, values, null, null)
                true
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "CaptainSmartPro")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                    out.flush()
                }
                ctx.sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)))
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun openLargePhotoDialog(ctx: Context, bmp: Bitmap, title: String) {
        try {
            val screenW = ctx.resources.displayMetrics.widthPixels
            val baseW = (screenW * 0.85f).toInt().coerceAtLeast(360)
            val aspect = if (bmp.width > 0) bmp.height.toFloat() / bmp.width.toFloat() else 1.3f
            val baseH = (baseW * aspect).toInt().coerceIn(300, 1100)

            val scroll = ScrollView(ctx)
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(20, 16, 20, 20)
                gravity = Gravity.CENTER_HORIZONTAL
            }

            val bigView = ImageView(ctx).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(baseW, baseH).apply {
                    bottomMargin = 14
                }
            }

            val dlBtn = Button(ctx).apply {
                text = "Download Photo"
                setOnClickListener {
                    val ok = saveBitmapToGallery(ctx, bmp, "ChatPhoto_Clear")
                    Toast.makeText(
                        ctx,
                        if (ok) "Photo downloaded to Gallery" else "Download failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            box.addView(bigView)
            box.addView(dlBtn)
            scroll.addView(box)

            AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton("Close", null)
                .show()
        } catch (_: Exception) {
            Toast.makeText(ctx, "Unable to open photo", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadAndStart(ctx: Context, hardwareId: String) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val nowMillis = System.currentTimeMillis()

        configurableTrialDays = prefs.getLong("trial_days_global", 3L).coerceAtLeast(0L)
        plan1MonthPrice = prefs.getInt("plan_1m_price", 49)
        plan2MonthPrice = prefs.getInt("plan_2m_price", 70)
        plan3MonthPrice = prefs.getInt("plan_3m_price", 99)

        adminMaxDotsAllowed = prefs.getInt("admin_max_dots", 30).coerceAtLeast(1)
        autoSlideEnabledGlobal = prefs.getBoolean("auto_slide_enabled_global", true)

        fbUrl = prefs.getString("social_fb", "") ?: ""
        waUrl = prefs.getString("social_wa", "") ?: ""
        tgUrl = prefs.getString("social_tg", "https://t.me/captain_smart_pro") ?: "https://t.me/captain_smart_pro"
        ytUrl = prefs.getString("social_yt", "") ?: ""
        updateTelegramUrl = prefs.getString("upd_tg_url", "") ?: ""
        updateWhatsappGroupUrl = prefs.getString("upd_wa_group_url", "") ?: ""
        requiredMinVersionCode = prefs.getInt("req_min_ver", 1)
        updateDeadlineMillis = prefs.getLong("upd_deadline", 0L)

        broadcastMessage = prefs.getString("broadcast_msg", "") ?: ""
        customAboutText = prefs.getString("custom_about_text", "") ?: ""
        customQrTitle = prefs.getString("custom_qr_title", "UPI / Rider Payment QR") ?: "UPI / Rider Payment QR"
        customQrBase64 = prefs.getString("custom_qr_b64", "") ?: ""
        sbiUpiId = prefs.getString("sbi_upi_id", "9954681428@naviaxis") ?: "9954681428@naviaxis"

        updateEnabledFlag = prefs.getBoolean("app_update_enabled", false)
        updateReleasedAtMillis = prefs.getLong("app_update_released_at", 0L)
        updateDelayHours = prefs.getLong("app_update_delay_hours", 24L).coerceAtLeast(0L)

        val lastInstalledVer = prefs.getInt("last_installed_ver", 0)
        if (lastInstalledVer > 0 && lastInstalledVer < currentAppVersionCode) {
            Toast.makeText(
                ctx,
                if (selectedLang == "HI") "आपका ऐप अपडेट हो चुका है!" else "Your app has been updated!",
                Toast.LENGTH_LONG
            ).show()
        }
        prefs.edit().putInt("last_installed_ver", currentAppVersionCode).apply()

        val riderName = prefs.getString("rider_full_name", "") ?: ""
        val riderMobile = cleanRiderId(prefs.getString("rider_mobile_id", "") ?: "")
        val riderVehicleKey = prefs.getString("rider_vehicle_type", "") ?: ""
        val riderPhotoB64 = prefs.getString("rider_photo_b64", "") ?: ""

        if (riderName.isBlank() || riderMobile.isBlank()) {
            showRiderRegistrationScreen(ctx, hardwareId, riderName, riderMobile, riderVehicleKey, riderPhotoB64)
            return
        }

        val riderId = riderMobile
        val isBlocked = prefs.getBoolean("blocked_$riderId", false)
        if (isBlocked) {
            showBlockedScreen(ctx, riderId, riderName)
            return
        }

        var trialStart = prefs.getLong("trial_start_$riderId", 0L)
        val hwTrialStart = prefs.getLong("hw_trial_start_$hardwareId", 0L)
        if (trialStart == 0L && hwTrialStart > 0L) {
            trialStart = hwTrialStart
            prefs.edit().putLong("trial_start_$riderId", trialStart).apply()
        } else if (trialStart == 0L) {
            trialStart = nowMillis
            prefs.edit()
                .putLong("trial_start_$riderId", trialStart)
                .putLong("hw_trial_start_$hardwareId", trialStart)
                .apply()
        }
        val activeUntil = prefs.getLong("active_until_$riderId", 0L)
        val trialEnd = trialStart + TimeUnit.DAYS.toMillis(configurableTrialDays)
        val hasActiveSub = nowMillis < activeUntil
        val inTrial = !hasActiveSub && (nowMillis < trialEnd)

        activeLocationRiderId = riderId
        activeLocationRiderName = riderName
        activeLocationVehicleKey = riderVehicleKey
        activeLocationPhotoB64 = riderPhotoB64
        activeLocationHardwareId = hardwareId

        try {
            val rootRef = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
            rootRef.child("riders").child(riderId).updateChildren(
                mapOf(
                    "riderId" to riderId,
                    "fullName" to riderName,
                    "mobile" to riderMobile,
                    "vehicleType" to (VehicleCategory.fromKey(riderVehicleKey)?.key ?: "bike"),
                    "hardwareId" to hardwareId,
                    "photoB64" to riderPhotoB64,
                    "trialStart" to trialStart,
                    "activeUntil" to activeUntil,
                    "online" to true,
                    "lastSeen" to nowMillis
                )
            )
            rootRef.child("config").get().addOnSuccessListener { snap ->
                val dbTrial = snap.child("trialDays").getValue(Long::class.java)
                if (dbTrial != null && dbTrial >= 0L) {
                    configurableTrialDays = dbTrial
                    prefs.edit().putLong("trial_days_global", configurableTrialDays).apply()
                }
                plan1MonthPrice = snap.child("plan1m").getValue(Int::class.java) ?: plan1MonthPrice
                plan2MonthPrice = snap.child("plan2m").getValue(Int::class.java) ?: plan2MonthPrice
                plan3MonthPrice = snap.child("plan3m").getValue(Int::class.java) ?: plan3MonthPrice

                val dbMaxDots = snap.child("maxDots").getValue(Int::class.java)
                if (dbMaxDots != null && dbMaxDots >= 1) {
                    adminMaxDotsAllowed = dbMaxDots
                    prefs.edit().putInt("admin_max_dots", adminMaxDotsAllowed).apply()
                }
                val dbAutoSlide = snap.child("autoSlideEnabled").getValue(Boolean::class.java)
                if (dbAutoSlide != null) {
                    autoSlideEnabledGlobal = dbAutoSlide
                    prefs.edit().putBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal).apply()
                }

                fbUrl = snap.child("facebook").getValue(String::class.java) ?: fbUrl
                waUrl = snap.child("whatsapp").getValue(String::class.java) ?: waUrl
                val dbTg = snap.child("telegram").getValue(String::class.java)
                if (!dbTg.isNullOrBlank()) tgUrl = dbTg
                ytUrl = snap.child("youtube").getValue(String::class.java) ?: ytUrl
                updateTelegramUrl = snap.child("updTgUrl").getValue(String::class.java) ?: updateTelegramUrl
                updateWhatsappGroupUrl = snap.child("updWaGroupUrl").getValue(String::class.java) ?: updateWhatsappGroupUrl
                requiredMinVersionCode = snap.child("reqMinVer").getValue(Int::class.java) ?: requiredMinVersionCode
                updateDeadlineMillis = snap.child("updDeadline").getValue(Long::class.java) ?: updateDeadlineMillis

                broadcastMessage = snap.child("broadcast").getValue(String::class.java) ?: broadcastMessage
                val dbAbout = snap.child("aboutText").getValue(String::class.java)
                if (!dbAbout.isNullOrBlank()) customAboutText = dbAbout
                customQrTitle = snap.child("qrTitle").getValue(String::class.java) ?: customQrTitle
                customQrBase64 = snap.child("qrBase64").getValue(String::class.java) ?: customQrBase64
                sbiUpiId = snap.child("sbiUpiId").getValue(String::class.java) ?: sbiUpiId

                val dbUpdEnabled = snap.child("updateEnabled").getValue(Boolean::class.java)
                if (dbUpdEnabled != null) updateEnabledFlag = dbUpdEnabled
                val dbUpdReleased = snap.child("updateReleasedAt").getValue(Long::class.java)
                if (dbUpdReleased != null) updateReleasedAtMillis = dbUpdReleased
                val dbUpdDelay = snap.child("updateDelayHours").getValue(Long::class.java)
                if (dbUpdDelay != null && dbUpdDelay >= 0L) updateDelayHours = dbUpdDelay

                prefs.edit()
                    .putInt("plan_1m_price", plan1MonthPrice)
                    .putInt("plan_2m_price", plan2MonthPrice)
                    .putInt("plan_3m_price", plan3MonthPrice)
                    .putString("social_fb", fbUrl)
                    .putString("social_wa", waUrl)
                    .putString("social_tg", tgUrl)
                    .putString("social_yt", ytUrl)
                    .putString("upd_tg_url", updateTelegramUrl)
                    .putString("upd_wa_group_url", updateWhatsappGroupUrl)
                    .putInt("req_min_ver", requiredMinVersionCode)
                    .putLong("upd_deadline", updateDeadlineMillis)
                    .putString("broadcast_msg", broadcastMessage)
                    .putString("custom_about_text", customAboutText)
                    .putString("custom_qr_title", customQrTitle)
                    .putString("custom_qr_b64", customQrBase64)
                    .putString("sbi_upi_id", sbiUpiId)
                    .putBoolean("app_update_enabled", updateEnabledFlag)
                    .putLong("app_update_released_at", updateReleasedAtMillis)
                    .putLong("app_update_delay_hours", updateDelayHours)
                    .apply()
            }
        } catch (_: Exception) {
        }

        val forceUpdateDue = currentAppVersionCode < requiredMinVersionCode &&
            (updateDeadlineMillis <= 0L || nowMillis >= updateDeadlineMillis)
        if (forceUpdateDue) {
            showUpdateDownloadLinksDialog(ctx)
            return
        }

        if (!hasActiveSub && !inTrial) {
            showPaymentLockScreen(ctx, riderId, riderName)
        } else {
            showRiderDashboard(ctx, riderId, riderName)
        }
    }

    private fun showBlockedScreen(ctx: Context, riderId: String, riderName: String) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(22, 72, 22, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(makeStyledButton(ctx, "🛡️ ADMIN", accentBlue).apply {
            textSize = 11f
            setOnClickListener { promptAdminPassport(ctx, riderId) }
        })
        col.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 14) })

        val card = makeCard(ctx, cardDark, accentRed)
        card.addView(TextView(ctx).apply {
            text = tr("🚫 Account Paused by Admin", "🚫 आपकी आईडी ब्लॉक है", "🚫 আপোনাৰ আইডি ব্লক হৈছে")
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F87171"))
        })
        card.addView(TextView(ctx).apply {
            text = tr(
                "\n$riderName ($riderId)\nWrite your issue (up to 200 words) below to send an unblock request to Admin.",
                "\n$riderName ($riderId)\nआईडी खुलवाने के लिए नीचे 200 शब्दों में अपनी समस्या लिखकर एडमिन को रिक्वेस्ट भेजें।",
                "\n$riderName ($riderId)\nআইডি খুলিবলৈ তলত ২০০ শব্দৰ ভিতৰত আপোনাৰ সমস্যা লিখি এডমিনলৈ অনুৰোধ পঠিয়াওক।"
            )
            textSize = 13f
            setTextColor(textWhite)
        })

        val wordCountTv = TextView(ctx).apply {
            text = tr("Words: 0 / 200", "शब्द: 0 / 200", "শব্দ: 0 / 200")
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 12, 0, 6)
        }

        val reqEt = EditText(ctx).apply {
            hint = tr(
                "Write your problem here (max 200 words)...",
                "यहाँ अपनी समस्या लिखें (अधिकतम 200 शब्द)...",
                "ইয়াত আপোনাৰ সমস্যা লিখক (সৰ্বাধিক ২০০ শব্দ)..."
            )
            setTextColor(textWhite)
            setHintTextColor(textMuted)
            textSize = 13f
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            background = make3dPill(cardElevated, borderSlate, 14f)
            setPadding(14, 12, 14, 12)
        }

        val sentHistoryTv = TextView(ctx).apply {
            text = prefs.getString("unblock_req_$riderId", "") ?: ""
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 10, 0, 6)
        }

        reqEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val words = countWords(s?.toString() ?: "")
                wordCountTv.text = tr("Words: $words / 200", "शब्द: $words / 200", "শব্দ: $words / 200")
                wordCountTv.setTextColor(if (words > 200) Color.parseColor("#F87171") else accentGold)
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val sendReqBtn = makeStyledButton(
            ctx,
            tr("📩 Send Unblock Request", "📩 आईडी खोलने की रिक्वेस्ट भेजें", "📩 আইডি খোলাৰ অনুৰোধ পঠিয়াওক"),
            accentGreen
        ).apply {
            setOnClickListener {
                val msg = reqEt.text.toString().trim()
                if (msg.isEmpty()) {
                    Toast.makeText(ctx, tr("Please write your message first", "कृपया पहले अपनी समस्या लिखें", "অনুগ্ৰহ কৰি প্ৰথমে আপোনাৰ সমস্যা লিখক"), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val words = countWords(msg)
                if (words > 200) {
                    Toast.makeText(ctx, tr("Please keep within 200 words ($words words)", "कृपया 200 शब्दों के अंदर लिखें ($words शब्द)", "অনুগ্ৰহ কৰি ২০০ শব্দৰ ভিতৰত লিখক ($words শব্দ)"), Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }

                val formattedReq = "[Unblock Request - $words words]: $msg"
                val prevHist = prefs.getString("unblock_req_$riderId", "") ?: ""
                val updatedHist = (prevHist + "\n• $formattedReq").trim()
                prefs.edit().putString("unblock_req_$riderId", updatedHist).apply()
                sentHistoryTv.text = updatedHist

                try {
                    val chatRef = FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("chats")
                        .child(riderId)
                    val key = chatRef.push().key
                    if (key != null) {
                        chatRef.child(key).setValue(
                            mapOf(
                                "sender" to "$riderName ($riderId) [BLOCKED]",
                                "message" to formattedReq,
                                "photoB64" to "",
                                "time" to System.currentTimeMillis()
                            )
                        )
                    }
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("riders")
                        .child(riderId)
                        .child("unblockRequest")
                        .setValue(formattedReq)
                } catch (_: Exception) {
                }

                reqEt.setText("")
                Toast.makeText(ctx, tr("Request sent to Admin", "आपकी रिक्वेस्ट एडमिन को भेज दी गई है", "আপোনাৰ অনুৰোধ এডমিনলৈ পঠিওৱা হৈছে"), Toast.LENGTH_LONG).show()
            }
        }

        card.addView(wordCountTv)
        card.addView(reqEt)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        card.addView(sendReqBtn)
        card.addView(sentHistoryTv)
        col.addView(card)
        scroll.addView(col)
        setContentView(scroll)
    }

    private fun showRiderRegistrationScreen(
        ctx: Context,
        hardwareId: String,
        existingName: String,
        existingMobile: String,
        existingVehicleKey: String,
        existingPhotoB64: String
    ) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        var photoB64 = existingPhotoB64
        var selectedVehicle: VehicleCategory? = VehicleCategory.fromKey(existingVehicleKey)

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(22, 72, 22, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 14)
        }
        topRow.addView(makeStyledButton(ctx, "🛡️ ADMIN", accentBlue).apply {
            textSize = 11f
            setOnClickListener { promptAdminPassport(ctx, existingMobile.ifBlank { hardwareId }) }
        })
        topRow.addView(TextView(ctx).apply {
            text = "  Captain Smart Pro"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        col.addView(topRow)

        val card = makeCard(ctx, cardDark, borderSlate)
        card.addView(TextView(ctx).apply {
            text = tr(
                "🪪 Fresh Rider Account (Name, Mobile & Vehicle)",
                "🪪 नया राइडर अकाउंट (नाम, मोबाइल व वाहन)",
                "🪪 নতুন ৰাইডাৰ একাউণ্ট (নাম, মোবাইল আৰু বাহন)"
            )
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 10)
        })

        val nameEt = makeStyledInput(ctx, existingName, tr("Full Name", "पूरा नाम", "সম্পূৰ্ণ নাম"))
        val mobileEt = makeStyledInput(ctx, existingMobile, tr("Mobile Number (Rider ID)", "मोबाइल नंबर (Rider ID)", "মোবাইল নম্বৰ (Rider ID)"))
        mobileEt.inputType = InputType.TYPE_CLASS_PHONE

        card.addView(nameEt)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        card.addView(mobileEt)

        card.addView(TextView(ctx).apply {
            text = tr("\n🚗 Tap Your Vehicle Icon:", "\n🚗 अपना वाहन आइकन चुनें:", "\n🚗 আপোনাৰ বাহনৰ আইকন বাছনি কৰক:")
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            setPadding(0, 4, 0, 8)
        })

        val vehicleStatusTv = TextView(ctx).apply {
            text = "Selected Vehicle: ${selectedVehicle?.label ?: "None (Tap an icon below)"}"
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 0, 0, 8)
        }

        val vehicleViews = mutableMapOf<VehicleCategory, LinearLayout>()

        fun refreshVehicleHighlight() {
            vehicleViews.forEach { (vType, box) ->
                val isChosen = vType == selectedVehicle
                box.background = make3dPill(
                    if (isChosen) accentBlue else cardElevated,
                    if (isChosen) accentGreenBright else borderSlate,
                    12f
                )
                box.alpha = if (isChosen) 1.0f else 0.78f
            }
            vehicleStatusTv.text = "Selected Vehicle: ${selectedVehicle?.label ?: "None"}"
        }

        val allVehicles = VehicleCategory.entries
        val rows = listOf(
            allVehicles.take(4),
            allVehicles.drop(4)
        )

        rows.forEach { rowItems ->
            val rowLayout = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            rowItems.forEachIndexed { idx, vType ->
                val tile = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(4, 10, 4, 10)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) leftMargin = 6
                    }
                    addView(ImageView(ctx).apply {
                        setImageDrawable(createVehicleIconDrawable(vType))
                        layoutParams = LinearLayout.LayoutParams(56, 56)
                    })
                    addView(TextView(ctx).apply {
                        text = vType.label
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(textWhite)
                        gravity = Gravity.CENTER
                        setPadding(0, 4, 0, 0)
                    })
                    setOnClickListener {
                        selectedVehicle = vType
                        refreshVehicleHighlight()
                    }
                }
                vehicleViews[vType] = tile
                rowLayout.addView(tile)
            }
            card.addView(rowLayout)
        }

        refreshVehicleHighlight()
        card.addView(vehicleStatusTv)

        val photoPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 8
                bottomMargin = 10
            }
            val bmp = decodeBase64Bitmap(photoB64)
            if (bmp != null) setImageBitmap(bmp)
        }

        val pickPhotoBtn = makeStyledButton(
            ctx,
            tr("📷 Choose Profile Photo", "📷 प्रोफ़ाइल फ़ोटो चुनें", "📷 প্ৰফাইল ফটো বাছনি কৰক"),
            cardElevated
        ).apply {
            textSize = 12f
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    photoB64 = b64
                    decodeBase64Bitmap(b64)?.let { photoPreview.setImageBitmap(it) }
                    Toast.makeText(ctx, "Profile photo uploaded", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val saveBtn = makeStyledButton(
            ctx,
            tr("▶️ START", "▶️ स्टार्ट करें", "▶️ আৰম্ভ কৰক"),
            accentGreen
        ).apply {
            setOnClickListener {
                val fullName = nameEt.text.toString().trim()
                val mobileId = cleanRiderId(mobileEt.text.toString().trim())
                val chosenVehicle = selectedVehicle
                if (fullName.isEmpty() || mobileId.length < 10) {
                    Toast.makeText(ctx, "Enter Full Name and valid Mobile Number", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (chosenVehicle == null) {
                    Toast.makeText(ctx, "Please tap a vehicle icon first", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val existingHwTrial = prefs.getLong("hw_trial_start_$hardwareId", 0L)
                val startTs = if (existingHwTrial > 0L) existingHwTrial else System.currentTimeMillis()
                prefs.edit()
                    .putString("rider_full_name", fullName)
                    .putString("rider_mobile_id", mobileId)
                    .putString("rider_vehicle_type", chosenVehicle.key)
                    .putString("rider_photo_b64", photoB64)
                    .putLong("trial_start_$mobileId", startTs)
                    .putLong("hw_trial_start_$hardwareId", startTs)
                    .remove("blocked_$mobileId")
                    .apply()
                loadAndStart(ctx, hardwareId)
            }
        }

        card.addView(photoPreview)
        card.addView(pickPhotoBtn)
        card.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 12) })
        card.addView(saveBtn)
        col.addView(card)

        scroll.addView(col)
        setContentView(scroll)
    }

    private fun promptAdminPassport(ctx: Context, targetRiderId: String) {
        val passEt = EditText(ctx).apply {
            hint = "Enter Admin Passport"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setPadding(28, 20, 28, 20)
        }
        AlertDialog.Builder(ctx)
            .setTitle("🛡️ Admin Login")
            .setView(passEt)
            .setPositiveButton("Unlock") { _, _ ->
                if (passEt.text.toString() == adminPassport) {
                    showAdminDashboardScreen(ctx, cleanRiderId(targetRiderId))
                } else {
                    Toast.makeText(ctx, tr("Invalid Passport", "गलत पासवर्ड", "ভুল পাছৱৰ্ড"), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAdminDashboardScreen(ctx: Context, defaultRiderId: String) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val totalRides = prefs.getInt("total_rides", 0)
        val totalEarnings = prefs.getInt("total_earnings", 0)
        val totalDistance = prefs.getFloat("total_distance", 0f)
        val hwId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(headerDark)
            setPadding(18, 72, 18, 16)
            gravity = Gravity.CENTER_VERTICAL
        }

        val adminLeftBtn = Button(ctx).apply {
            text = "🛡️ ADMIN"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = make3dPill(accentBlue, accentGold, 12f)
            setPadding(12, 8, 12, 8)
            setOnClickListener {
                Toast.makeText(ctx, "Admin Active • Target ID: $defaultRiderId", Toast.LENGTH_SHORT).show()
            }
        }

        val brandCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 10
            }
        }
        brandCol.addView(TextView(ctx).apply {
            text = "Captain Smart Pro"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        brandCol.addView(TextView(ctx).apply {
            text = "Admin Panel • Dibrugarh Fleet"
            textSize = 11f
            setTextColor(textMuted)
        })

        val adminDotsBtn = Button(ctx).apply {
            text = "⋮"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(14, 6, 14, 6)
        }

        topBar.addView(adminLeftBtn)
        topBar.addView(brandCol)
        topBar.addView(adminDotsBtn)
        root.addView(topBar)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(16, 14, 16, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val totalRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }
        val onlineRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }
        val offlineRidersTv = TextView(ctx).apply {
            text = "0"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        }

        val paymentAlertCard = makeCard(ctx, Color.parseColor("#1D1807"), accentGold)
        val paymentAlertTv = TextView(ctx).apply {
            text = "🔔 Payment Alerts: Checking..."
            textSize = 12f
            setTextColor(accentGold)
        }
        paymentAlertCard.addView(paymentAlertTv)
        col.addView(paymentAlertCard)

        val top3Row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }

        val totalCard = makeClickableMetricBox(ctx, "👥 Total Riders", totalRidersTv, "Tap List", cardElevated, accentGold, 6) {
            openRidersListDialog(ctx, onlyOnline = false)
        }
        val onlineCard = makeClickableMetricBox(ctx, "🟢 Online Riders", onlineRidersTv, "Tap Online", cardElevated, accentGold, 6) {
            openRidersListDialog(ctx, onlyOnline = true)
        }
        val offlineCard = makeClickableMetricBox(ctx, "⚫ Offline Riders", offlineRidersTv, "Tap All", cardElevated, accentGold, 0) {
            openRidersListDialog(ctx, onlyOnline = false)
        }

        top3Row.addView(totalCard)
        top3Row.addView(onlineCard)
        top3Row.addView(offlineCard)
        col.addView(top3Row)

        val mid2Row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        mid2Row.addView(makeMetricCard(ctx, "💰 Total Earning", "₹$totalEarnings", "Live", cardElevated, accentGold, 6))
        mid2Row.addView(makeMetricCard(ctx, "🏍️ Total Rides", "$totalRides", "Trips", cardElevated, accentGold, 0))
        col.addView(mid2Row)

        val summaryCard = makeCard(ctx, cardDark, borderSlate)
        summaryCard.addView(TextView(ctx).apply {
            text = "📊 Today's Summary"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 8)
        })
        summaryCard.addView(TextView(ctx).apply {
            text = "Rides: $totalRides   |   Earnings: ₹$totalEarnings   |   Distance: ${String.format(Locale.US, "%.1f", totalDistance)} Km"
            textSize = 13f
            setTextColor(accentGreenBright)
        })
        col.addView(summaryCard)

        val msgCard = makeCard(ctx, cardDark, borderSlate)
        msgCard.addView(TextView(ctx).apply {
            text = "📢 Send Message to All Riders"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        })
        val broadcastInputEt = makeStyledInput(ctx, broadcastMessage, "Type your message here...")
        msgCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        msgCard.addView(broadcastInputEt)
        msgCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })

        val msgBtnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        msgBtnRow.addView(makeStyledButton(ctx, "📨 Send Message", accentBlue).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                val msg = broadcastInputEt.text.toString().trim()
                broadcastMessage = msg
                prefs.edit().putString("broadcast_msg", msg).apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .child("broadcast")
                        .setValue(msg)
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Message sent to all riders", Toast.LENGTH_SHORT).show()
            }
        })
        msgBtnRow.addView(makeStyledButton(ctx, "👥 All Riders", accentPurple).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener { openRidersListDialog(ctx, onlyOnline = false) }
        })
        msgCard.addView(msgBtnRow)
        col.addView(msgCard)

        col.addView(buildCompactSocialLinksCard(ctx))

        try {
            val now = System.currentTimeMillis()
            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("riders")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        var totalCount = 0
                        var onlineCount = 0
                        for (child in snapshot.children) {
                            totalCount++
                            val lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                            val isOnlineFlag = child.child("online").getValue(Boolean::class.java) ?: false
                            if (isOnlineFlag && (now - lastSeen) < TimeUnit.MINUTES.toMillis(15)) {
                                onlineCount++
                            }
                        }
                        val offlineCount = (totalCount - onlineCount).coerceAtLeast(0)
                        totalRidersTv.text = totalCount.toString()
                        onlineRidersTv.text = onlineCount.toString()
                        offlineRidersTv.text = offlineCount.toString()
                    }
                    override fun onCancelled(error: DatabaseError) {}
                })

            FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("payment_requests")
                .addValueEventListener(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        val pendingList = mutableListOf<String>()
                        for (req in snapshot.children) {
                            val status = req.child("status").getValue(String::class.java) ?: ""
                            if (status == "PENDING_APPROVAL") {
                                val rName = req.child("riderName").getValue(String::class.java) ?: "Rider"
                                val rId = req.child("riderId").getValue(String::class.java) ?: (req.key ?: "")
                                val planInfo = req.child("planLabel").getValue(String::class.java) ?: ""
                                pendingList.add(if (planInfo.isNotBlank()) "$rName ($rId - $planInfo)" else "$rName ($rId)")
                            }
                        }
                        paymentAlertTv.text = if (pendingList.isEmpty()) {
                            "🔔 Payment Alerts: No pending payment requests"
                        } else {
                            "🔔 Payment Alert (${pendingList.size}): ${pendingList.joinToString(", ")} — Open ⋮ > 💳 Subscription"
                        }
                    }
                    override fun onCancelled(error: DatabaseError) {}
                })
        } catch (_: Exception) {
            paymentAlertTv.text = "🔔 Payment Alerts: Local mode active"
        }

        val mSub = "💳 Subscription (Days +/-)"
        val mPlans = "🏷️ Plan Prices & UPI"
        val mTrial = "⏳ Free Trial Days"
        val mDotsSlide = "🎯 Dot Limit & Auto Slide (1–30+)"
        val mAboutEdit = "✏️ Edit About Text"
        val mUpdateCtrl = "🔄 App Update Control & Links (TG/WA Group)"
        val mChat = "💬 Rider Chat & Voice Listen"
        val mBlock = "🛡️ Block / Unblock Rider"
        val mQrLinks = "📱 QR Code & Social Links"
        val mFresh = "🔄 Reset Login (Fresh Account)"
        val mLang = "🌐 Language"
        val mBack = "🏍️ Rider Panel"

        adminDotsBtn.setOnClickListener {
            val popup = PopupMenu(ctx, adminDotsBtn)
            popup.menu.add(mSub)
            popup.menu.add(mPlans)
            popup.menu.add(mTrial)
            popup.menu.add(mDotsSlide)
            popup.menu.add(mAboutEdit)
            popup.menu.add(mUpdateCtrl)
            popup.menu.add(mChat)
            popup.menu.add(mBlock)
            popup.menu.add(mQrLinks)
            popup.menu.add(mFresh)
            popup.menu.add(mLang)
            popup.menu.add(mBack)
            popup.setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    mSub -> openSubscriptionManagerDialog(ctx, defaultRiderId)
                    mPlans -> openPlanPricesDialog(ctx)
                    mTrial -> openTrialManagerDialog(ctx, defaultRiderId)
                    mDotsSlide -> openAdminDotAndSlideDialog(ctx)
                    mAboutEdit -> openAdminAboutEditorDialog(ctx)
                    mUpdateCtrl -> openAdminAppUpdateControlDialog(ctx)
                    mChat -> openAdminRiderChatDialog(ctx, defaultRiderId)
                    mBlock -> openBlockRiderDialog(ctx, defaultRiderId)
                    mQrLinks -> openAdminQrAndLinksDialog(ctx)
                    mFresh -> confirmFreshAccountReset(ctx, hwId)
                    mLang -> openLanguageSelectionDialog(ctx) {
                        showAdminDashboardScreen(ctx, defaultRiderId)
                    }
                    mBack -> loadAndStart(ctx, hwId)
                }
                true
            }
            popup.show()
        }

        scroll.addView(col)
        root.addView(scroll)
        setContentView(root)
    }

    private fun openAdminDotAndSlideDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val maxDotsEt = EditText(ctx).apply {
            hint = "Max Dots Allowed (e.g. 30, 50, 10)"
            setText(adminMaxDotsAllowed.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val slideSw = Switch(ctx).apply {
            text = "Enable Right-to-Left Auto Slide Path"
            isChecked = autoSlideEnabledGlobal
        }
        box.addView(TextView(ctx).apply { text = "Admin Max Dots Limit (1 to 30+):" })
        box.addView(maxDotsEt)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        box.addView(slideSw)

        AlertDialog.Builder(ctx)
            .setTitle("🎯 Dot Limit & Auto Slide")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val maxDotsVal = maxDotsEt.text.toString().trim().toIntOrNull()?.coerceIn(1, 100) ?: 30
                val slideOn = slideSw.isChecked
                adminMaxDotsAllowed = maxDotsVal
                autoSlideEnabledGlobal = slideOn
                prefs.edit()
                    .putInt("admin_max_dots", adminMaxDotsAllowed)
                    .putBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal)
                    .apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "maxDots" to adminMaxDotsAllowed,
                                "autoSlideEnabled" to autoSlideEnabledGlobal
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    "Saved: Max Dots = $adminMaxDotsAllowed • Auto Slide = ${if (slideOn) "ON" else "OFF"}",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAdminAppUpdateControlDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }

        val enableSw = Switch(ctx).apply {
            text = "Enable App New Update System"
            isChecked = updateEnabledFlag
        }

        val minVerEt = EditText(ctx).apply {
            hint = "Required Version Code (Current: $currentAppVersionCode)"
            setText(requiredMinVersionCode.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        val delayEt = EditText(ctx).apply {
            hint = "Delay Hours (e.g. 24 or 0 for instant)"
            setText(updateDelayHours.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        val updTgEt = EditText(ctx).apply {
            hint = "Update Telegram Link"
            setText(updateTelegramUrl.ifBlank { tgUrl })
        }

        val updWaGrpEt = EditText(ctx).apply {
            hint = "Update WhatsApp Group Link"
            setText(updateWhatsappGroupUrl)
        }

        box.addView(enableSw)
        box.addView(TextView(ctx).apply { text = "Min Version Code:" })
        box.addView(minVerEt)
        box.addView(TextView(ctx).apply { text = "Wait Hours Before Lock (0 = Now):" })
        box.addView(delayEt)
        box.addView(TextView(ctx).apply { text = "Update Telegram Link:" })
        box.addView(updTgEt)
        box.addView(TextView(ctx).apply { text = "Update WhatsApp Group Link:" })
        box.addView(updWaGrpEt)

        AlertDialog.Builder(ctx)
            .setTitle("🔄 App Update Control & Links")
            .setView(box)
            .setPositiveButton("Save Settings") { _, _ ->
                val newEnabled = enableSw.isChecked
                val newMinVer = minVerEt.text.toString().trim().toIntOrNull() ?: requiredMinVersionCode
                val newDelay = delayEt.text.toString().trim().toLongOrNull()?.coerceAtLeast(0L) ?: 24L
                val newUpdTg = updTgEt.text.toString().trim()
                val newUpdWaGrp = updWaGrpEt.text.toString().trim()
                val now = System.currentTimeMillis()
                val newReleasedAt = if (newEnabled && (!updateEnabledFlag || updateReleasedAtMillis <= 0L)) {
                    now
                } else {
                    updateReleasedAtMillis
                }

                updateEnabledFlag = newEnabled
                requiredMinVersionCode = newMinVer
                updateDelayHours = newDelay
                updateReleasedAtMillis = newReleasedAt
                updateDeadlineMillis = if (newDelay <= 0L) 0L else (now + TimeUnit.HOURS.toMillis(newDelay))
                updateTelegramUrl = newUpdTg
                updateWhatsappGroupUrl = newUpdWaGrp

                prefs.edit()
                    .putBoolean("app_update_enabled", updateEnabledFlag)
                    .putInt("req_min_ver", requiredMinVersionCode)
                    .putLong("app_update_delay_hours", updateDelayHours)
                    .putLong("app_update_released_at", updateReleasedAtMillis)
                    .putLong("upd_deadline", updateDeadlineMillis)
                    .putString("upd_tg_url", updateTelegramUrl)
                    .putString("upd_wa_group_url", updateWhatsappGroupUrl)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "updateEnabled" to updateEnabledFlag,
                                "reqMinVer" to requiredMinVersionCode,
                                "updateDelayHours" to updateDelayHours,
                                "updateReleasedAt" to updateReleasedAtMillis,
                                "updDeadline" to updateDeadlineMillis,
                                "updTgUrl" to updateTelegramUrl,
                                "updWaGroupUrl" to updateWhatsappGroupUrl
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Update settings saved", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private data class RiderEntry(
        val rId: String,
        val name: String,
        val mobile: String,
        val vehicleTypeKey: String?,
        val photoB64: String,
        val isOnline: Boolean,
        val lat: Double?,
        val lng: Double?,
        val locTime: Long,
        val movementStatus: String = "Live",
        val remainingDays: Long = 0L
    )

    private fun openSingleRiderActionsDialog(ctx: Context, entry: RiderEntry, refreshList: () -> Unit) {
        val vLabel = VehicleCategory.safeLabel(entry.vehicleTypeKey)
        val hasCoords = entry.lat != null && entry.lng != null && (entry.lat != 0.0 || entry.lng != 0.0)
        val locText = if (entry.isOnline) {
            if (hasCoords) {
                "ONLINE • $vLabel • ${entry.movementStatus}: ${String.format(Locale.US, "%.5f", entry.lat)}, ${String.format(Locale.US, "%.5f", entry.lng)}"
            } else {
                "ONLINE • $vLabel • ${entry.movementStatus} (Waiting GPS)"
            }
        } else {
            if (hasCoords) {
                "OFFLINE • $vLabel • Last Location: ${String.format(Locale.US, "%.5f", entry.lat)}, ${String.format(Locale.US, "%.5f", entry.lng)}"
            } else {
                "OFFLINE • $vLabel • Last Location: N/A"
            }
        }

        val options = arrayOf(
            "📞 Call Rider (${entry.mobile})",
            "💬 Chat & Voice Listen",
            "📍 Open Live Location on Map",
            "💳 Subscription Days (+/-) [Left: ${entry.remainingDays}d]",
            "🛡️ Block / Unblock Rider",
            "🗑️ Delete Rider (Allow Fresh Account)"
        )

        AlertDialog.Builder(ctx)
            .setTitle("${entry.name} (${entry.mobile})\nVehicle: $vLabel • Remaining: ${entry.remainingDays} days\n$locText")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (entry.mobile.isNotBlank()) {
                            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${entry.mobile}")))
                        }
                    }
                    1 -> openAdminRiderChatDialog(ctx, entry.rId)
                    2 -> {
                        if (hasCoords) {
                            val label = Uri.encode("${entry.name} ($vLabel)")
                            val geoUri = Uri.parse("geo:${entry.lat},${entry.lng}?q=${entry.lat},${entry.lng}($label)")
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                            } catch (_: Exception) {
                                Toast.makeText(ctx, locText, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(ctx, "Rider location not available right now", Toast.LENGTH_SHORT).show()
                        }
                    }
                    3 -> openSubscriptionManagerDialog(ctx, entry.rId)
                    4 -> openBlockRiderDialog(ctx, entry.rId)
                    5 -> {
                        AlertDialog.Builder(ctx)
                            .setTitle("🗑️ Delete Rider")
                            .setMessage("Delete ${entry.name} (${entry.mobile})? They can create a fresh account with the same number.")
                            .setPositiveButton("Delete") { _, _ ->
                                deleteRiderFromAdmin(ctx, entry.rId, refreshList)
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmFreshAccountReset(ctx: Context, hardwareId: String) {
        AlertDialog.Builder(ctx)
            .setTitle("🔄 Fresh Account Reset")
            .setMessage("Clear local rider login, stats, and trial cache so you can start a fresh account?")
            .setPositiveButton("Clear & Reset") { _, _ ->
                resetLocalLoginForFreshAccount(ctx, hardwareId)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openBlockRiderDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanId)
        }
        val blockSw = Switch(ctx).apply {
            text = "Block Rider Access"
            isChecked = prefs.getBoolean("blocked_$cleanId", false)
        }
        box.addView(TextView(ctx).apply { text = "Rider ID (Mobile Number):" })
        box.addView(riderIdEt)
        box.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 10) })
        box.addView(blockSw)

        AlertDialog.Builder(ctx)
            .setTitle("🛡️ Block / Unblock Rider")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                if (targetId.isEmpty()) return@setPositiveButton
                val blocked = blockSw.isChecked
                prefs.edit().putBoolean("blocked_$targetId", blocked).apply()
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("riders")
                        .child(targetId)
                        .child("blocked")
                        .setValue(blocked)
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    if (blocked) "Rider $targetId blocked" else "Rider $targetId unblocked",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openPlanPricesDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val p1Et = EditText(ctx).apply {
            hint = "1 Month Price (₹)"
            setText(plan1MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val p2Et = EditText(ctx).apply {
            hint = "2 Months Price (₹)"
            setText(plan2MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val p3Et = EditText(ctx).apply {
            hint = "3 Months Price (₹)"
            setText(plan3MonthPrice.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val sbiEt = EditText(ctx).apply {
            hint = "UPI ID (e.g. 9954681428@naviaxis)"
            setText(sbiUpiId)
        }

        box.addView(TextView(ctx).apply { text = "1 Month Plan (₹):" })
        box.addView(p1Et)
        box.addView(TextView(ctx).apply { text = "2 Months Plan (₹):" })
        box.addView(p2Et)
        box.addView(TextView(ctx).apply { text = "3 Months Plan (₹):" })
        box.addView(p3Et)
        box.addView(TextView(ctx).apply { text = "UPI ID:" })
        box.addView(sbiEt)

        AlertDialog.Builder(ctx)
            .setTitle("🏷️ Plan Prices & UPI")
            .setView(box)
            .setPositiveButton("Save Prices") { _, _ ->
                plan1MonthPrice = p1Et.text.toString().trim().toIntOrNull() ?: 49
                plan2MonthPrice = p2Et.text.toString().trim().toIntOrNull() ?: 70
                plan3MonthPrice = p3Et.text.toString().trim().toIntOrNull() ?: 99
                sbiUpiId = sbiEt.text.toString().trim().ifEmpty { "9954681428@naviaxis" }

                prefs.edit()
                    .putInt("plan_1m_price", plan1MonthPrice)
                    .putInt("plan_2m_price", plan2MonthPrice)
                    .putInt("plan_3m_price", plan3MonthPrice)
                    .putString("sbi_upi_id", sbiUpiId)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "plan1m" to plan1MonthPrice,
                                "plan2m" to plan2MonthPrice,
                                "plan3m" to plan3MonthPrice,
                                "sbiUpiId" to sbiUpiId
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(
                    ctx,
                    "Saved: 1M ₹$plan1MonthPrice | 2M ₹$plan2MonthPrice | 3M ₹$plan3MonthPrice | UPI: $sbiUpiId",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openRidersListDialog(ctx: Context, onlyOnline: Boolean) {
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        val searchEt = EditText(ctx).apply {
            hint = "🔍 Search by name, mobile or vehicle..."
            setPadding(16, 12, 16, 12)
        }
        val listContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 10, 0, 0)
        }
        listContainer.addView(TextView(ctx).apply {
            text = "Loading riders..."
            textSize = 13f
        })
        box.addView(searchEt)
        box.addView(listContainer)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle(if (onlyOnline) "🟢 Online Riders (Tap for Actions)" else "👥 Total Riders (Tap for Actions)")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()

        val allEntries = mutableListOf<RiderEntry>()

        fun loadEntriesFromDb() {
            try {
                val now = System.currentTimeMillis()
                FirebaseDatabase.getInstance().reference.child("captain_smart_pro").child("riders")
                    .get()
                    .addOnSuccessListener { snap ->
                        allEntries.clear()
                        for (child in snap.children) {
                            val rId = cleanRiderId(child.child("riderId").getValue(String::class.java) ?: (child.key ?: ""))
                            val name = child.child("fullName").getValue(String::class.java) ?: "Unknown"
                            val mobile = cleanRiderId(child.child("mobile").getValue(String::class.java) ?: rId)
                            val vehicleTypeKey = child.child("vehicleType").getValue(String::class.java)
                            val photoB64 = child.child("photoB64").getValue(String::class.java) ?: ""
                            val lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                            val isOnline = (child.child("online").getValue(Boolean::class.java) ?: false) &&
                                ((now - lastSeen) < TimeUnit.MINUTES.toMillis(15))
                            val lat = if (isOnline) {
                                child.child("lat").getValue(Double::class.java)
                            } else {
                                child.child("lastLat").getValue(Double::class.java) ?: child.child("lat").getValue(Double::class.java)
                            }
                            val lng = if (isOnline) {
                                child.child("lng").getValue(Double::class.java)
                            } else {
                                child.child("lastLng").getValue(Double::class.java) ?: child.child("lng").getValue(Double::class.java)
                            }
                            val locTime = child.child("locationUpdatedAt").getValue(Long::class.java) ?: 0L
                            val moveStatus = child.child("movementStatus").getValue(String::class.java) ?: "Live"
                            val trialStart = child.child("trialStart").getValue(Long::class.java) ?: 0L
                            val activeUntil = child.child("activeUntil").getValue(Long::class.java) ?: 0L
                            val customTrial = child.child("customTrialDays").getValue(Long::class.java)
                            val remDays = computeRemainingDays(trialStart, activeUntil, customTrial, now)
                            if (onlyOnline && !isOnline) continue
                            allEntries.add(
                                RiderEntry(
                                    rId, name, mobile, vehicleTypeKey, photoB64,
                                    isOnline, lat, lng, locTime, moveStatus, remDays
                                )
                            )
                        }
                        renderEntries(searchEt.text.toString())
                    }
            } catch (_: Exception) {
                listContainer.removeAllViews()
                listContainer.addView(TextView(ctx).apply { text = "Unable to load riders list." })
            }
        }

        renderEntries = label@{ filterQuery: String ->
            listContainer.removeAllViews()
            val q = filterQuery.trim().lowercase(Locale.US)
            var count = 0
            for (entry in allEntries) {
                val vCat = VehicleCategory.fromKey(entry.vehicleTypeKey) ?: VehicleCategory.BIKE
                val vLabel = vCat.label
                if (q.isNotEmpty() &&
                    !entry.name.lowercase(Locale.US).contains(q) &&
                    !entry.mobile.lowercase(Locale.US).contains(q) &&
                    !vLabel.lowercase(Locale.US).contains(q)
                ) {
                    continue
                }
                count++
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 10, 0, 10)
                    setOnClickListener {
                        openSingleRiderActionsDialog(ctx, entry) { loadEntriesFromDb() }
                    }
                }
                val bmp = decodeBase64Bitmap(entry.photoB64)
                val photoView = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(90, 90).apply { rightMargin = 8 }
                    if (bmp != null) setImageBitmap(bmp)
                }
                val vehicleIconView = ImageView(ctx).apply {
                    setImageDrawable(createVehicleIconDrawable(vCat))
                    layoutParams = LinearLayout.LayoutParams(62, 62).apply { rightMargin = 10 }
                }
                val hasCoords = entry.lat != null && entry.lng != null && (entry.lat != 0.0 || entry.lng != 0.0)
                val locInfo = if (entry.isOnline) {
                    if (hasCoords) {
                        "\nLive (${entry.movementStatus}): ${String.format(Locale.US, "%.4f", entry.lat)}, ${String.format(Locale.US, "%.4f", entry.lng)}"
                    } else {
                        "\nLive (${entry.movementStatus}): Waiting for GPS"
                    }
                } else {
                    if (hasCoords) {
                        "\nLast Location: ${String.format(Locale.US, "%.4f", entry.lat)}, ${String.format(Locale.US, "%.4f", entry.lng)}"
                    } else {
                        "\nLast Location: N/A"
                    }
                }
                val detailsTv = TextView(ctx).apply {
                    text = "${entry.name} (${entry.mobile})\nVehicle: $vLabel • ${entry.remainingDays} days left • ${if (entry.isOnline) "ONLINE" else "OFFLINE"}$locInfo"
                    textSize = 12f
                }
                row.addView(photoView)
                row.addView(vehicleIconView)
                row.addView(detailsTv)
                listContainer.addView(row)
            }
            if (count == 0) {
                listContainer.addView(TextView(ctx).apply {
                    text = if (onlyOnline) "No riders online right now." else "No matching riders found."
                })
            }
        }

        searchEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderEntries(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        loadEntriesFromDb()
    }

    private var renderEntries: (String) -> Unit = {}

    private fun openSubscriptionManagerDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanId)
        }
        val daysEt = EditText(ctx).apply {
            hint = "Days (e.g. 30, 60, 90, 7, -5)"
            setText("30")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        box.addView(TextView(ctx).apply { text = "Rider ID (Mobile Number):" })
        box.addView(riderIdEt)
        box.addView(TextView(ctx).apply { text = "Subscription Days (Activate / Free Days / Reduce):" })
        box.addView(daysEt)

        AlertDialog.Builder(ctx)
            .setTitle("💳 Subscription Manager")
            .setView(box)
            .setPositiveButton("Approve & Apply") { _, _ ->
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                val days = daysEt.text.toString().trim().toLongOrNull() ?: 0L
                val newUntil = (System.currentTimeMillis() + TimeUnit.DAYS.toMillis(days)).coerceAtLeast(0L)
                prefs.edit().putLong("active_until_$targetId", newUntil).apply()
                try {
                    val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
                    root.child("riders").child(targetId).updateChildren(
                        mapOf(
                            "activeUntil" to newUntil,
                            "updatedAt" to System.currentTimeMillis()
                        )
                    )
                    root.child("payment_requests").child(targetId).child("status").setValue("APPROVED")
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Approved $days days for Rider ID $targetId", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openTrialManagerDialog(ctx: Context, defaultRiderId: String) {
        val cleanId = cleanRiderId(defaultRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider ID (Mobile Number)"
            setText(cleanId)
        }
        val trialEt = EditText(ctx).apply {
            hint = "Free Trial Days (e.g. 3, 7, 30)"
            setText(configurableTrialDays.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        box.addView(TextView(ctx).apply { text = "Rider ID:" })
        box.addView(riderIdEt)
        box.addView(TextView(ctx).apply { text = "Free Trial Days:" })
        box.addView(trialEt)

        AlertDialog.Builder(ctx)
            .setTitle("⏳ Free Trial Manager")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val tDays = trialEt.text.toString().trim().toLongOrNull() ?: 3L
                val targetId = cleanRiderId(riderIdEt.text.toString().trim())
                configurableTrialDays = tDays.coerceAtLeast(0L)
                prefs.edit().putLong("trial_days_global", configurableTrialDays).apply()
                try {
                    val root = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
                    root.child("config").child("trialDays").setValue(configurableTrialDays)
                    if (targetId.isNotEmpty()) {
                        root.child("riders").child(targetId).child("customTrialDays").setValue(configurableTrialDays)
                    }
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Trial set to $configurableTrialDays days", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAdminRiderChatDialog(ctx: Context, defaultRiderId: String) {
        val cleanDefaultId = cleanRiderId(defaultRiderId)
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val riderIdEt = EditText(ctx).apply {
            hint = "Rider Mobile Number (ID)"
            setText(cleanDefaultId)
        }
        val messagesBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 12)
        }
        val msgEt = EditText(ctx).apply { hint = "Reply to rider..." }
        val sendBtn = Button(ctx).apply { text = "Send Reply" }
        val callBtn = Button(ctx).apply { text = "📞 Call Rider" }

        var activeListener: ValueEventListener? = null
        var activeRefPath: String? = null

        fun attachLiveChatListener(rawId: String) {
            val targetId = cleanRiderId(rawId)
            if (targetId.isBlank()) return
            try {
                val dbRef = FirebaseDatabase.getInstance().reference
                    .child("captain_smart_pro")
                    .child("chats")
                    .child(targetId)
                if (activeListener != null && activeRefPath != null) {
                    FirebaseDatabase.getInstance().reference.child(activeRefPath!!).removeEventListener(activeListener!!)
                }
                activeRefPath = "captain_smart_pro/chats/$targetId"
                val listener = object : ValueEventListener {
                    override fun onDataChange(snap: DataSnapshot) {
                        messagesBox.removeAllViews()
                        for (item in snap.children) {
                            val sender = item.child("sender").getValue(String::class.java) ?: "User"
                            val text = item.child("message").getValue(String::class.java) ?: ""
                            val photoB64 = item.child("photoB64").getValue(String::class.java) ?: ""
                            if (text.isNotBlank()) {
                                val msgRow = LinearLayout(ctx).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    setPadding(0, 4, 0, 4)
                                }
                                val msgTv = TextView(ctx).apply {
                                    this.text = "$sender: $text"
                                    textSize = 13f
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                val speakMsgBtn = Button(ctx).apply {
                                    this.text = "🔊 Listen"
                                    textSize = 11f
                                    setPadding(12, 4, 12, 4)
                                    setOnClickListener {
                                        applyTtsLanguageAndSoftVoice()
                                        speakText(ctx, true, text)
                                    }
                                }
                                msgRow.addView(msgTv)
                                if (!sender.startsWith("Admin")) {
                                    msgRow.addView(speakMsgBtn)
                                }
                                messagesBox.addView(msgRow)
                            }
                            val bmp = decodeBase64Bitmap(photoB64)
                            if (bmp != null) {
                                val thumbView = ImageView(ctx).apply {
                                    setImageBitmap(bmp)
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    adjustViewBounds = true
                                    layoutParams = LinearLayout.LayoutParams(440, 440).apply {
                                        topMargin = 6
                                        bottomMargin = 10
                                    }
                                    setOnClickListener { openLargePhotoDialog(ctx, bmp, "Photo from $sender") }
                                }
                                messagesBox.addView(thumbView)
                            }
                        }
                    }
                    override fun onCancelled(error: DatabaseError) {}
                }
                activeListener = listener
                dbRef.addValueEventListener(listener)
            } catch (_: Exception) {
            }
        }

        attachLiveChatListener(cleanDefaultId)

        callBtn.setOnClickListener {
            val num = cleanRiderId(riderIdEt.text.toString().trim())
            if (num.isEmpty()) Toast.makeText(ctx, "Enter Rider Mobile ID", Toast.LENGTH_SHORT).show()
            else ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")))
        }

        sendBtn.setOnClickListener {
            val targetId = cleanRiderId(riderIdEt.text.toString().trim())
            val txt = msgEt.text.toString().trim()
            if (targetId.isEmpty() || txt.isEmpty()) return@setOnClickListener
            attachLiveChatListener(targetId)
            try {
                val chatRef = FirebaseDatabase.getInstance().reference
                    .child("captain_smart_pro")
                    .child("chats")
                    .child(targetId)
                val key = chatRef.push().key
                if (key != null) {
                    chatRef.child(key).setValue(
                        mapOf(
                            "sender" to "Admin",
                            "message" to txt,
                            "photoB64" to "",
                            "time" to System.currentTimeMillis()
                        )
                    )
                }
                msgEt.setText("")
                Toast.makeText(ctx, "Sent", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(ctx, "Send failed", Toast.LENGTH_SHORT).show()
            }
        }

        box.addView(riderIdEt)
        box.addView(callBtn)
        box.addView(messagesBox)
        box.addView(msgEt)
        box.addView(sendBtn)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("💬 Rider Chat & Voice Listen")
            .setView(scroll)
            .setOnDismissListener {
                if (activeListener != null && activeRefPath != null) {
                    try { FirebaseDatabase.getInstance().reference.child(activeRefPath!!).removeEventListener(activeListener!!) }
                    catch (_: Exception) {}
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openAdminQrAndLinksDialog(ctx: Context) {
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val qrTitleEt = EditText(ctx).apply {
            hint = "QR Code Title"
            setText(customQrTitle)
        }
        var tempQrB64 = customQrBase64
        val qrPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(240, 240).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 8
                bottomMargin = 8
            }
            val bmp = decodeBase64Bitmap(tempQrB64)
            if (bmp != null) setImageBitmap(bmp)
        }
        val pickQrBtn = Button(ctx).apply {
            text = "📱 Select My QR Code Image"
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    tempQrB64 = b64
                    decodeBase64Bitmap(b64)?.let { qrPreview.setImageBitmap(it) }
                    Toast.makeText(ctx, "QR image selected", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val fbEt = EditText(ctx).apply { hint = "Facebook Link"; setText(fbUrl) }
        val waEt = EditText(ctx).apply { hint = "WhatsApp Link"; setText(waUrl) }
        val tgEt = EditText(ctx).apply {
            hint = "Telegram Channel Link"
            setText(tgUrl.ifBlank { "https://t.me/captain_smart_pro" })
        }
        val ytEt = EditText(ctx).apply { hint = "YouTube Link"; setText(ytUrl) }

        box.addView(qrTitleEt)
        box.addView(qrPreview)
        box.addView(pickQrBtn)
        box.addView(fbEt)
        box.addView(waEt)
        box.addView(tgEt)
        box.addView(ytEt)
        box.addView(Button(ctx).apply {
            text = "💾 Save QR & Social Links"
            setOnClickListener {
                customQrTitle = qrTitleEt.text.toString().trim().ifEmpty { "UPI / Rider Payment QR" }
                customQrBase64 = tempQrB64
                fbUrl = fbEt.text.toString().trim()
                waUrl = waEt.text.toString().trim()
                tgUrl = tgEt.text.toString().trim().ifEmpty { "https://t.me/captain_smart_pro" }
                ytUrl = ytEt.text.toString().trim()

                prefs.edit()
                    .putString("custom_qr_title", customQrTitle)
                    .putString("custom_qr_b64", customQrBase64)
                    .putString("social_fb", fbUrl)
                    .putString("social_wa", waUrl)
                    .putString("social_tg", tgUrl)
                    .putString("social_yt", ytUrl)
                    .apply()

                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("config")
                        .updateChildren(
                            mapOf(
                                "qrTitle" to customQrTitle,
                                "qrBase64" to customQrBase64,
                                "facebook" to fbUrl,
                                "whatsapp" to waUrl,
                                "telegram" to tgUrl,
                                "youtube" to ytUrl
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "QR & Social Links Saved", Toast.LENGTH_SHORT).show()
            }
        })
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle("📱 QR Code & Social Links")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openRiderLiveChatDialog(ctx: Context, rawRiderId: String, riderName: String) {
        val riderId = cleanRiderId(rawRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        var attachPhotoB64 = ""

        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val chatTv = TextView(ctx).apply {
            text = prefs.getString("local_chat_$riderId", "No messages yet.") ?: "No messages yet."
            textSize = 13f
            setPadding(0, 0, 0, 10)
        }
        val msgEt = EditText(ctx).apply {
            hint = tr("Type or speak message...", "संदेश लिखें या बोलें...", "বাৰ্তা লিখক বা কওক...")
        }
        val photoPreview = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(180, 180).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = 6
                bottomMargin = 6
            }
        }
        val pickPhotoBtn = Button(ctx).apply {
            text = tr("📷 Attach Photo", "📷 फ़ोटो लगाएं", "📷 ফটো সংলগ্ন কৰক")
            setOnClickListener {
                pickPhotoFromGallery(ctx) { b64 ->
                    attachPhotoB64 = b64
                    decodeBase64Bitmap(b64)?.let { photoPreview.setImageBitmap(it) }
                    Toast.makeText(ctx, "Photo attached", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val sendBtn = Button(ctx).apply {
            text = tr("📤 Send", "📤 भेजें", "📤 পঠিয়াওক")
            setOnClickListener {
                val txt = msgEt.text.toString().trim()
                if (txt.isEmpty() && attachPhotoB64.isBlank()) return@setOnClickListener
                val line = if (attachPhotoB64.isNotBlank()) "$txt [Photo]" else txt
                val updated = (chatTv.text.toString() + "\n$riderName ($riderId): $line").trim()
                chatTv.text = updated
                prefs.edit().putString("local_chat_$riderId", updated).apply()

                try {
                    val chatRef = FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("chats")
                        .child(riderId)
                    val key = chatRef.push().key
                    if (key != null) {
                        chatRef.child(key).setValue(
                            mapOf(
                                "sender" to "$riderName ($riderId)",
                                "riderId" to riderId,
                                "message" to txt,
                                "photoB64" to attachPhotoB64,
                                "time" to System.currentTimeMillis()
                            )
                        )
                    }
                } catch (_: Exception) {
                }
                msgEt.setText("")
                attachPhotoB64 = ""
                photoPreview.setImageDrawable(null)
            }
        }

        box.addView(chatTv)
        box.addView(msgEt)
        box.addView(photoPreview)
        box.addView(pickPhotoBtn)
        box.addView(sendBtn)
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle(tr("💬 Live Chat", "💬 लाइव चैट", "💬 লাইভ চেট"))
            .setView(scroll)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openRiderSettingsDialog(
        ctx: Context,
        riderId: String,
        pickupEt: EditText,
        swPickupLimit: Switch,
        dropEt: EditText,
        swDropLimit: Switch,
        amountEt: EditText,
        swFareLimit: Switch,
        swAiHelp: Switch,
        swOnlyOlaRapido: Switch,
        swSoundTts: Switch,
        swAutoAccept: Switch,
        swScreenshot: Switch,
        onSaved: () -> Unit
    ) {
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 20)
        }
        val pEt = EditText(ctx).apply {
            hint = tr("Pickup Distance (Km)", "पिकअप दूरी (किमी)", "পিকআপ দূৰত্ব (কিঃমিঃ)")
            setText(pickupEt.text.toString())
        }
        val pSw = Switch(ctx).apply {
            text = tr("Pickup Limit (On/Off)", "पिकअप सीमा (On/Off)", "পিকআপ সীমা (On/Off)")
            isChecked = swPickupLimit.isChecked
        }
        val dEt = EditText(ctx).apply {
            hint = tr("Drop / Trip Distance (Km)", "ड्रॉप / ट्रिप दूरी (किमी)", "ড্ৰপ দূৰত্ব (কিঃমিঃ)")
            setText(dropEt.text.toString())
        }
        val dSw = Switch(ctx).apply {
            text = tr("Drop Limit (On/Off)", "ड्रॉप सीमा (On/Off)", "ড্ৰপ সীমা (On/Off)")
            isChecked = swDropLimit.isChecked
        }
        val aEt = EditText(ctx).apply {
            hint = tr("Ride Amount / Fare (₹)", "राइड अमाउंट / किराया (₹)", "ৰাইড ভাড়া / অমাউণ্ট (₹)")
            setText(amountEt.text.toString())
        }
        val fSw = Switch(ctx).apply {
            text = tr("Fare / Amount Limit (On/Off)", "किराया / अमाउंट सीमा (On/Off)", "ভাড়া / অমাউণ্ট সীমা (On/Off)")
            isChecked = swFareLimit.isChecked
        }
        val aiSw = Switch(ctx).apply {
            text = tr("AI Help (On/Off)", "AI हेल्प (On/Off)", "AI সহায় (On/Off)")
            isChecked = swAiHelp.isChecked
        }
        val s1 = Switch(ctx).apply {
            text = tr("Only Ola/Rapido", "केवल Ola/Rapido", "কেৱল Ola/Rapido")
            isChecked = swOnlyOlaRapido.isChecked
        }
        val s2 = Switch(ctx).apply {
            text = tr("Play Sound / TTS", "आवाज़ / TTS चलाएं", "আৱাজ / TTS চলাওক")
            isChecked = swSoundTts.isChecked
        }
        val s3 = Switch(ctx).apply {
            text = tr("Auto Clicker", "ऑटो क्लिकर", "অটো ক্লিকাৰ")
            isChecked = swAutoAccept.isChecked
        }
        val s4 = Switch(ctx).apply {
            text = tr("Screenshot Save to Gallery", "स्क्रीनशॉट गैलरी में सेव करें", "স্ক্ৰীণশ্বট গেলাৰীত ছেভ কৰক")
            isChecked = swScreenshot.isChecked
        }

        box.addView(TextView(ctx).apply { text = tr("Pickup Distance (Km):", "पिकअप दूरी (किमी):", "পিকআপ (কিঃমিঃ):") })
        box.addView(pEt)
        box.addView(pSw)
        box.addView(TextView(ctx).apply { text = tr("Drop / Trip Distance (Km):", "ड्रॉप / ट्रिप दूरी (किमी):", "ড্ৰপ (কিঃমিঃ):") })
        box.addView(dEt)
        box.addView(dSw)
        box.addView(TextView(ctx).apply { text = tr("Fare / Amount (₹):", "किराया / अमाउंट (₹):", "ভাড়া / অমাউণ্ট (₹):") })
        box.addView(aEt)
        box.addView(fSw)
        box.addView(aiSw)
        box.addView(s1)
        box.addView(s2)
        box.addView(s3)
        box.addView(s4)
        box.addView(TextView(ctx).apply {
            text = "\nRider ID: $riderId"
            textSize = 12f
        })
        scroll.addView(box)

        AlertDialog.Builder(ctx)
            .setTitle(tr("⚙️ Settings", "⚙️ सेटिंग्स", "⚙️ ছেটিংছ"))
            .setView(scroll)
            .setPositiveButton(tr("Save", "सेव करें", "ছেভ কৰক")) { _, _ ->
                pickupEt.setText(pEt.text.toString().trim())
                swPickupLimit.isChecked = pSw.isChecked
                dropEt.setText(dEt.text.toString().trim())
                swDropLimit.isChecked = dSw.isChecked
                amountEt.setText(aEt.text.toString().trim())
                swFareLimit.isChecked = fSw.isChecked
                swAiHelp.isChecked = aiSw.isChecked
                swOnlyOlaRapido.isChecked = s1.isChecked
                swSoundTts.isChecked = s2.isChecked
                swAutoAccept.isChecked = s3.isChecked
                swScreenshot.isChecked = s4.isChecked
                onSaved()
            }
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun openRiderLinksDialog(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        box.addView(buildCompactSocialLinksCard(ctx))
        AlertDialog.Builder(ctx)
            .setTitle(tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ"))
            .setView(box)
            .setNegativeButton(tr("Close", "बंद करें", "বন্ধ কৰক"), null)
            .show()
    }

    private fun showPaymentLockScreen(ctx: Context, riderId: String, riderName: String) {
        var selectedPlanLabel = "1 Month"
        var selectedPlanAmount = plan1MonthPrice

        val scroll = ScrollView(ctx).apply {
            setBackgroundColor(bgDark)
            setPadding(22, 72, 22, 116)
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 14)
        }
        topRow.addView(makeStyledButton(ctx, "🛡️ ADMIN", accentBlue).apply {
            textSize = 11f
            setOnClickListener { promptAdminPassport(ctx, riderId) }
        })
        topRow.addView(TextView(ctx).apply {
            text = "  Captain Smart Pro"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        col.addView(topRow)

        val planCard = makeCard(ctx, cardDark, borderSlate)
        planCard.addView(TextView(ctx).apply {
            text = tr("🏷️ Select Subscription Plan (UPI)", "🏷️ प्लान चुनें और UPI से पेमेंट करें", "🏷️ প্লেন বাছনি কৰক আৰু UPI পেমেণ্ট কৰক")
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 8)
        })
        val selectedPlanTv = TextView(ctx).apply {
            text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
            textSize = 12f
            setTextColor(accentGreenBright)
            setPadding(0, 0, 0, 10)
        }
        planCard.addView(selectedPlanTv)

        planCard.addView(makeStyledButton(ctx, "1 Month — ₹$plan1MonthPrice (Open UPI)", accentBlue).apply {
            textSize = 12f
            setOnClickListener {
                selectedPlanLabel = "1 Month"
                selectedPlanAmount = plan1MonthPrice
                selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
            }
        })
        planCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        planCard.addView(makeStyledButton(ctx, "2 Months — ₹$plan2MonthPrice (Open UPI)", accentPurple).apply {
            textSize = 12f
            setOnClickListener {
                selectedPlanLabel = "2 Months"
                selectedPlanAmount = plan2MonthPrice
                selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
            }
        })
        planCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 8) })
        planCard.addView(makeStyledButton(ctx, "3 Months — ₹$plan3MonthPrice (Open UPI)", accentTeal).apply {
            textSize = 12f
            setOnClickListener {
                selectedPlanLabel = "3 Months"
                selectedPlanAmount = plan3MonthPrice
                selectedPlanTv.text = "Selected: $selectedPlanLabel (₹$selectedPlanAmount) • UPI: $sbiUpiId"
                launchUpiAppIntent(ctx, selectedPlanAmount, selectedPlanLabel, riderId)
            }
        })
        col.addView(planCard)

        val payCard = makeCard(ctx, cardDark, accentGold).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        payCard.addView(TextView(ctx).apply {
            text = "$riderName ($riderId)\nUPI ID: $sbiUpiId"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
        })
        payCard.addView(TextView(ctx).apply {
            text = customQrTitle
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 10)
        })
        payCard.addView(ImageView(ctx).apply {
            val uploadedQr = decodeBase64Bitmap(customQrBase64)
            setImageBitmap(uploadedQr ?: generateQrMatrix("$sbiUpiId|$customQrTitle"))
            layoutParams = LinearLayout.LayoutParams(320, 320).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        })
        col.addView(payCard)

        col.addView(makeStyledButton(
            ctx,
            tr("✅ I Have Paid • Notify Admin", "✅ मैंने पेमेंट कर दिया • एडमिन को बताएं", "✅ মই পেমেণ্ট কৰিলোঁ • এডমিনক জনাওক"),
            accentGreen
        ).apply {
            setOnClickListener {
                try {
                    FirebaseDatabase.getInstance().reference
                        .child("captain_smart_pro")
                        .child("payment_requests")
                        .child(riderId)
                        .setValue(
                            mapOf(
                                "riderId" to riderId,
                                "riderName" to riderName,
                                "planLabel" to "$selectedPlanLabel (₹$selectedPlanAmount)",
                                "sbiUpiId" to sbiUpiId,
                                "status" to "PENDING_APPROVAL",
                                "time" to System.currentTimeMillis()
                            )
                        )
                } catch (_: Exception) {
                }
                Toast.makeText(ctx, "Payment notification sent ($selectedPlanLabel)", Toast.LENGTH_LONG).show()
            }
        })
        col.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 12) })
        col.addView(makeStyledButton(
            ctx,
            tr("💬 Live Chat", "💬 लाइव चैट", "💬 লাইভ চেট"),
            accentPurple
        ).apply {
            setOnClickListener { openRiderLiveChatDialog(ctx, riderId, riderName) }
        })
        col.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 14) })
        col.addView(buildCompactSocialLinksCard(ctx))

        scroll.addView(col)
        setContentView(scroll)
    }

    private fun makeStatusPillBadge(ctx: Context, isOn: Boolean): TextView {
        return TextView(ctx).apply {
            text = if (isOn) "ON" else "OFF"
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (isOn) Color.BLACK else textMuted)
            background = make3dPill(
                if (isOn) accentGold else Color.parseColor("#241D0B"),
                if (isOn) Color.parseColor("#FEF08A") else borderSlate,
                10f
            )
            setPadding(10, 4, 10, 4)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = 6 }
        }
    }

    private fun updateStatusPillBadge(badge: TextView, isOn: Boolean) {
        badge.text = if (isOn) "ON" else "OFF"
        badge.setTextColor(if (isOn) Color.BLACK else textMuted)
        badge.background = make3dPill(
            if (isOn) accentGold else Color.parseColor("#241D0B"),
            if (isOn) Color.parseColor("#FEF08A") else borderSlate,
            10f
        )
    }

    private fun showRiderDashboard(ctx: Context, rawRiderId: String, riderName: String) {
        val riderId = cleanRiderId(rawRiderId)
        val prefs = ctx.getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val pickupDef = prefs.getString("pickup_km", "1.0") ?: "1.0"
        val pickupLimitDef = prefs.getBoolean("pickup_limit_on", true)
        val dropDef = prefs.getString("drop_km", "4.0") ?: "4.0"
        val dropLimitDef = prefs.getBoolean("drop_limit_on", false)
        val fareDef = prefs.getString("fare_rs", "20") ?: "20"
        val fareLimitDef = prefs.getBoolean("fare_limit_on", true)
        val aiHelpDef = prefs.getBoolean("ai_help_on", true)
        val vehicleCat = VehicleCategory.fromKey(prefs.getString("rider_vehicle_type", "bike")) ?: VehicleCategory.BIKE

        val maxAllowed = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
        val riderDotsCount = prefs.getInt("rider_dot_count", minOf(5, maxAllowed)).coerceIn(1, maxAllowed)

        val totalRides = prefs.getInt("total_rides", 0)
        val totalEarnings = prefs.getInt("total_earnings", 0)
        val targetAmt = dailyTargetRs

        if (totalEarnings >= targetAmt) {
            Toast.makeText(
                ctx,
                "🎉 Congratulations! Daily Target ₹$targetAmt completed! Keep taking rides.",
                Toast.LENGTH_LONG
            ).show()
        }

        var isEngineActivated = prefs.getBoolean("engine_activated_live", false)
        var isAutoClickerEnabled = prefs.getBoolean("auto_accept_live", false)
        var isParcelModeOn = prefs.getBoolean("parcel_mode_on", false)
        var gameSingleTapMode = prefs.getBoolean("game_single_tap_mode", false)
        var tapSpeedMs = prefs.getLong("repeat_tap_interval_ms", 450L)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgDark)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(headerDark)
            setPadding(16, 72, 16, 16)
            gravity = Gravity.CENTER_VERTICAL
        }

        val leftAdminBtn = Button(ctx).apply {
            text = "🛡️ ADMIN"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(12, 8, 12, 8)
            setOnClickListener { promptAdminPassport(ctx, riderId) }
        }

        val riderVehicleBadge = ImageView(ctx).apply {
            setImageDrawable(createVehicleIconDrawable(vehicleCat))
            layoutParams = LinearLayout.LayoutParams(52, 52).apply { leftMargin = 8 }
        }

        val brandCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 8
            }
        }
        brandCol.addView(TextView(ctx).apply {
            text = "Captain Smart Pro"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGreenBright)
        })
        brandCol.addView(TextView(ctx).apply {
            text = "$riderName • $riderId • ${vehicleCat.label}"
            textSize = 11f
            setTextColor(textMuted)
        })

        val riderDotsBtn = Button(ctx).apply {
            text = "⋮"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(14, 6, 14, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = 6 }
        }

        topBar.addView(leftAdminBtn)
        topBar.addView(riderVehicleBadge)
        topBar.addView(brandCol)
        topBar.addView(riderDotsBtn)
        root.addView(topBar)

        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val homeScroll = ScrollView(ctx).apply { setPadding(18, 14, 18, 116) }
        val homeLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val statsStrip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = make3dPill(cardElevated, accentGold, 14f)
            setPadding(10, 10, 10, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        statsStrip.addView(TextView(ctx).apply {
            text = "Today's Rides: $totalRides"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        statsStrip.addView(TextView(ctx).apply {
            text = "| Today's Earning: ₹$totalEarnings |"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(accentGold)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
        })
        statsStrip.addView(TextView(ctx).apply {
            text = if (totalEarnings >= targetAmt) "Target: ₹$targetAmt 🎉" else "Target: ₹$targetAmt"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        homeLayout.addView(statsStrip)

        val healthCard = makeCard(ctx, cardElevated, borderSlate)
        val healthStatusTv = TextView(ctx).apply {
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        }
        val healthActionRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 0)
        }
        val btnAccShortcut = makeStyledButton(ctx, "♿ Downloaded Apps", accentBlue).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 4 }
            setOnClickListener { openAccessibilityScreen(ctx) }
        }
        val btnBatShortcut = makeStyledButton(ctx, "🔋 Battery Settings", accentPurple).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 4
                rightMargin = 4
            }
            setOnClickListener { openBatterySettingsScreen(ctx) }
        }
        val btnOverlayShortcut = makeStyledButton(ctx, "🎯 Side Token", accentTeal).apply {
            textSize = 10f
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 4 }
            setOnClickListener {
                showInScreenSideTokenPanel(
                    ctx = ctx,
                    parentContainer = frame,
                    initialDots = prefs.getInt("rider_dot_count", riderDotsCount),
                    maxDots = prefs.getInt("admin_max_dots", maxAllowed)
                ) {}
            }
        }
        healthActionRow.addView(btnAccShortcut)
        healthActionRow.addView(btnBatShortcut)
        healthActionRow.addView(btnOverlayShortcut)
        healthCard.addView(healthStatusTv)
        healthCard.addView(healthActionRow)
        homeLayout.addView(healthCard)

        if (broadcastMessage.isNotBlank()) {
            val noticeCard = makeCard(ctx, cardElevated, accentGold)
            noticeCard.addView(TextView(ctx).apply {
                text = tr("📢 Notice: ", "📢 सूचना: ", "📢 জাননী: ") + broadcastMessage
                textSize = 12f
                setTextColor(accentGold)
            })
            homeLayout.addView(noticeCard)
        }

        val fleetCard = makeCard(ctx, cardDark, accentGold)
        val fleetRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val fleetLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        fleetLeft.addView(TextView(ctx).apply {
            text = "⚡ Auto Clicker • Game & Multi-Tap"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
        })
        fleetLeft.addView(TextView(ctx).apply {
            text = "Dibrugarh Fleet Dispatcher (${vehicleCat.label})"
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 4, 0, 4)
        })
        val fleetStateTv = TextView(ctx).apply {
            text = if (isEngineActivated && isAutoClickerEnabled) {
                tr("✅ Active • Multi-Tap ON", "✅ सक्रिय • मल्टी-टैप चालू", "✅ সক্ৰিয় • মাল্টি-টেপ চালু")
            } else if (isEngineActivated) {
                tr("✅ Engine Activated • Location Live", "✅ इंजन एक्टिव • लोकेशन लाइव", "✅ ইঞ্জিন এক্টিভ • লোকেচন লাইভ")
            } else {
                tr("⏸️ Standby (Open ⋮ to Activate Engine)", "⏸️ स्टैंडबाय (⋮ से इंजन एक्टिव करें)", "⏸️ ষ্টেণ্ডবাই (⋮ ৰ পৰা ইঞ্জিন এক্টিভ কৰক)")
            }
            textSize = 12f
            setTextColor(if (isEngineActivated) accentGreenBright else Color.parseColor("#F87171"))
        }
        val gpsSyncTv = TextView(ctx).apply {
            text = formatLastSyncAge(System.currentTimeMillis())
            textSize = 11f
            setTextColor(accentGreenBright)
            setPadding(0, 4, 0, 0)
        }
        val dotSlideInfoTv = TextView(ctx).apply {
            val activeDotNow = prefs.getInt("rider_dot_count", riderDotsCount)
            val curMaxNow = prefs.getInt("admin_max_dots", maxAllowed)
            val floatNow = prefs.getBoolean("floating_overlay_active", floatingBubbleView != null)
            val modeTxt = if (gameSingleTapMode) "Game-1Tap" else "Multi"
            text = "🎯 $modeTxt • Points: $activeDotNow/$curMaxNow • Speed:${tapSpeedMs}ms • Bar:${if (floatNow) "ON" else "OFF"}"
            textSize = 11f
            setTextColor(textMuted)
            setPadding(0, 2, 0, 0)
        }
        fleetLeft.addView(fleetStateTv)
        fleetLeft.addView(gpsSyncTv)
        fleetLeft.addView(dotSlideInfoTv)

        val syncDashboardFromPrefs: () -> Unit = {
            isEngineActivated = prefs.getBoolean("engine_activated_live", isEngineActivated)
            isAutoClickerEnabled = prefs.getBoolean("auto_accept_live", isAutoClickerEnabled)
            gameSingleTapMode = prefs.getBoolean("game_single_tap_mode", gameSingleTapMode)
            tapSpeedMs = prefs.getLong("repeat_tap_interval_ms", tapSpeedMs)
            val activeDotNow = prefs.getInt("rider_dot_count", riderDotsCount)
            val curMaxNow = prefs.getInt("admin_max_dots", maxAllowed)
            val floatNow = prefs.getBoolean("floating_overlay_active", floatingBubbleView != null)
            val modeTxt = if (gameSingleTapMode) "Game-1Tap" else "Multi"
            dotSlideInfoTv.text = "🎯 $modeTxt • Points: $activeDotNow/$curMaxNow • Speed:${tapSpeedMs}ms • Bar:${if (floatNow) "ON" else "OFF"}"
        }

        fun updateHealthBanner() {
            val accOk = isAccessibilityEnabledForThisApp(ctx)
            val ovOk = canDrawOverlay(ctx)
            val (batPct, charging) = getBatteryStatusInfo(ctx)
            val batSafe = isIgnoringBatteryOptimizations(ctx)
            val caughtCount = prefs.getInt("auto_accepted_count", 0)
            val accLabel = if (accOk) "♿ Acc: ON" else "♿ Acc: OFF"
            val ovLabel = if (ovOk) "🫧 Ov: ON" else "🫧 Ov: Ready"
            val batLabel = "🔋 $batPct%${if (charging) " ⚡" else ""} (${if (batSafe) "No Limit" else "Opt"})"
            healthStatusTv.text = "$accLabel  |  $ovLabel  |  $batLabel  |  ⚡ $caughtCount"
            healthStatusTv.setTextColor(if (accOk && batPct > 15) accentGreenBright else Color.parseColor("#F87171"))

            if (!charging && batPct <= 15 && !lowBatteryAlertSpoken) {
                lowBatteryAlertSpoken = true
                speakText(ctx, true, "चेतावनी: फ़ोन की बैटरी $batPct प्रतिशत बची है, कृपया चार्ज पर लगाएं।")
            } else if (batPct > 20 || charging) {
                lowBatteryAlertSpoken = false
            }
        }
        updateHealthBanner()
        onResumeRefreshCallback = {
            gpsSyncTv.text = formatLastSyncAge(System.currentTimeMillis())
            updateHealthBanner()
            syncDashboardFromPrefs()
        }

        val gpsUiHandler = Handler(Looper.getMainLooper())
        val gpsUiRunnable = object : Runnable {
            override fun run() {
                gpsSyncTv.text = formatLastSyncAge(System.currentTimeMillis())
                updateHealthBanner()
                syncDashboardFromPrefs()
                gpsUiHandler.postDelayed(this, 4_000L)
            }
        }
        gpsUiHandler.post(gpsUiRunnable)

        fun makeInlineValueBox(defVal: String, hintVal: String, isDecimal: Boolean): EditText {
            return EditText(ctx).apply {
                setText(defVal)
                hint = hintVal
                setTextColor(textWhite)
                setHintTextColor(textMuted)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                inputType = if (isDecimal) {
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                } else {
                    InputType.TYPE_CLASS_NUMBER
                }
                background = make3dPill(cardDark, accentGold, 10f)
                setPadding(10, 6, 10, 6)
                layoutParams = LinearLayout.LayoutParams(126, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    rightMargin = 6
                }
            }
        }

        val pickupEt = makeInlineValueBox(pickupDef, "Km", true)
        val dropEt = makeInlineValueBox(dropDef, "Km", true)
        val amountEt = makeInlineValueBox(fareDef, "₹", false)
        val dotsCountEt = makeInlineValueBox(riderDotsCount.toString(), "1-$maxAllowed", false)

        val rulesSummaryTv = TextView(ctx).apply {
            textSize = 12f
            setTextColor(accentGold)
            setPadding(0, 0, 0, 10)
        }

        val swPickupLimit = Switch(ctx).apply { isChecked = pickupLimitDef }
        val swDropLimit = Switch(ctx).apply { isChecked = dropLimitDef }
        val swFareLimit = Switch(ctx).apply { isChecked = fareLimitDef }
        val swAiHelp = Switch(ctx).apply { isChecked = aiHelpDef }
        val swOnlyOlaRapido = Switch(ctx).apply { isChecked = prefs.getBoolean("only_ola_rapido_on", true) }
        val swSoundTts = Switch(ctx).apply { isChecked = prefs.getBoolean("sound_tts_on", true) }
        val swAutoClicker = Switch(ctx).apply { isChecked = true }
        val swScreenshot = Switch(ctx).apply { isChecked = prefs.getBoolean("screenshot_gallery_on", true) }

        val badgePickup = makeStatusPillBadge(ctx, swPickupLimit.isChecked)
        val badgeDrop = makeStatusPillBadge(ctx, swDropLimit.isChecked)
        val badgeFare = makeStatusPillBadge(ctx, swFareLimit.isChecked)
        val badgeAiHelp = makeStatusPillBadge(ctx, swAiHelp.isChecked)
        val badgeOlaRapido = makeStatusPillBadge(ctx, swOnlyOlaRapido.isChecked)
        val badgeSoundTts = makeStatusPillBadge(ctx, swSoundTts.isChecked)
        val badgeAutoClicker = makeStatusPillBadge(ctx, swAutoClicker.isChecked)
        val badgeScreenshot = makeStatusPillBadge(ctx, swScreenshot.isChecked)

        val refreshRulesSummary: () -> Unit = {
            val pKm = pickupEt.text.toString().trim().ifEmpty { "1.0" }
            val dKm = dropEt.text.toString().trim().ifEmpty { "4.0" }
            val fRs = amountEt.text.toString().trim().ifEmpty { "20" }
            val pOn = swPickupLimit.isChecked
            val dOn = swDropLimit.isChecked
            val fOn = swFareLimit.isChecked
            val noteTxt = prefs.getString("rider_profile_note", "")?.trim().orEmpty()
            val notePart = if (noteTxt.isNotEmpty()) " • Note: $noteTxt" else ""
            rulesSummaryTv.text = if (shouldAcceptOrderDirectly(pOn, dOn, fOn)) {
                "Monitor: Open Ride / Game Mode • सभी दूरी/किराया सीमाएँ (Pickup, Drop, Fare) OFF$notePart"
            } else {
                val pPart = if (pOn) "Pickup <= ${pKm}Km (ON)" else "Pickup $pKm (OFF)"
                val dPart = if (dOn) "Drop <= ${dKm}Km (ON)" else "Drop $dKm (OFF)"
                val fPart = if (fOn) "Fare >= ₹$fRs (ON)" else "Fare ₹$fRs (OFF)"
                "$pPart • $dPart • $fPart$notePart"
            }
        }
        refreshRulesSummary()

        swPickupLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgePickup, isChecked)
            prefs.edit().putBoolean("pickup_limit_on", isChecked).apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा पिकअप ON" else "दूरी/किराया सीमा पिकअप OFF")
        }
        swDropLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeDrop, isChecked)
            prefs.edit().putBoolean("drop_limit_on", isChecked).apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा ड्रॉप ON" else "दूरी/किराया सीमा ड्रॉप OFF")
        }
        swFareLimit.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeFare, isChecked)
            prefs.edit().putBoolean("fare_limit_on", isChecked).apply()
            refreshRulesSummary()
            speakText(ctx, swSoundTts.isChecked, if (isChecked) "दूरी/किराया सीमा किराया ON" else "दूरी/किराया सीमा किराया OFF")
        }
        swAiHelp.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeAiHelp, isChecked)
            prefs.edit().putBoolean("ai_help_on", isChecked).apply()
            speakSwitchState(ctx, swSoundTts.isChecked, tr("AI Help", "AI हेल्प", "AI সহায়"), isChecked)
        }
        swOnlyOlaRapido.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeOlaRapido, isChecked)
            prefs.edit().putBoolean("only_ola_rapido_on", isChecked).apply()
            speakSwitchState(ctx, swSoundTts.isChecked, tr("Only Ola Rapido", "केवल ओला रैपिडो", "কেৱল ওলা ৰেপিড'"), isChecked)
        }
        swSoundTts.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeSoundTts, isChecked)
            prefs.edit().putBoolean("sound_tts_on", isChecked).apply()
            speakText(
                ctx,
                true,
                if (isChecked) tr("Voice alert is on", "आवाज़ सूचना चालू है", "আৱাজ সতৰ্কবাণী চালু হৈছে")
                else tr("Voice alert is off", "आवाज़ सूचना बंद है", "আৱাজ সতৰ্কবাণী বন্ধ কৰা হৈছে")
            )
        }
        swAutoClicker.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeAutoClicker, isChecked)
            speakSwitchState(ctx, swSoundTts.isChecked, tr("Auto clicker", "ऑटो क्लिकर", "অটো ক্লিকাৰ"), isChecked)
        }
        swScreenshot.setOnCheckedChangeListener { _, isChecked ->
            updateStatusPillBadge(badgeScreenshot, isChecked)
            prefs.edit().putBoolean("screenshot_gallery_on", isChecked).apply()
            speakSwitchState(ctx, swSoundTts.isChecked, tr("Screenshot save", "स्क्रीनशॉट सेव", "স্ক্ৰীণশ্বট ছেভ"), isChecked)
        }

        val savePrefsAction: () -> Unit = {
            refreshRulesSummary()
            val curMax = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            val chosenDots = (dotsCountEt.text.toString().trim().toIntOrNull() ?: riderDotsCount).coerceIn(1, curMax)
            dotsCountEt.setText(chosenDots.toString())
            val floatNow = prefs.getBoolean("floating_overlay_active", floatingBubbleView != null)
            val modeTxt = if (gameSingleTapMode) "Game-1Tap" else "Multi"
            dotSlideInfoTv.text = "🎯 $modeTxt • Points: $chosenDots/$curMax • Speed:${tapSpeedMs}ms • Bar:${if (floatNow) "ON" else "OFF"}"
            prefs.edit()
                .putString("pickup_km", pickupEt.text.toString().trim())
                .putBoolean("pickup_limit_on", swPickupLimit.isChecked)
                .putString("drop_km", dropEt.text.toString().trim())
                .putBoolean("drop_limit_on", swDropLimit.isChecked)
                .putString("fare_rs", amountEt.text.toString().trim())
                .putBoolean("fare_limit_on", swFareLimit.isChecked)
                .putInt("rider_dot_count", chosenDots)
                .putBoolean("game_single_tap_mode", gameSingleTapMode)
                .putLong("repeat_tap_interval_ms", tapSpeedMs)
                .putBoolean("ai_help_on", swAiHelp.isChecked)
                .putBoolean("only_ola_rapido_on", swOnlyOlaRapido.isChecked)
                .putBoolean("sound_tts_on", swSoundTts.isChecked)
                .putBoolean("screenshot_gallery_on", swScreenshot.isChecked)
                .putBoolean("parcel_mode_on", isParcelModeOn)
                .apply()
            if (floatingBubbleView != null && overlayWindowManager != null) {
                rebuildFloatingDots(ctx.applicationContext, overlayWindowManager!!, chosenDots)
            }
            speakText(ctx, swSoundTts.isChecked, tr("Rider preferences saved", "सेटिंग्स सेव हो गई हैं", "ৰাইডাৰ ছেটিংছ ছেভ কৰা হৈছে"))
            Toast.makeText(ctx, tr("Preferences Saved", "सेटिंग्स सेव हुईं", "ছেটিংছ ছেভ হ'ল"), Toast.LENGTH_SHORT).show()
        }

        val activateEngineNow: () -> Unit = {
            isEngineActivated = true
            prefs.edit().putBoolean("engine_activated_live", true).apply()
            val vKey = prefs.getString("rider_vehicle_type", "bike")
            val pB64 = prefs.getString("rider_photo_b64", "") ?: ""
            val hw = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
            startLocationLoop(riderId, riderName, vKey, pB64, hw)
            pushRiderLiveLocation(ctx, riderId, riderName, vKey, pB64, hw)
            gpsSyncTv.text = formatLastSyncAge(System.currentTimeMillis())
            fleetStateTv.text = tr("✅ Engine Activated • Location Live", "✅ इंजन एक्टिव • लोकेशन लाइव", "✅ ইঞ্জিন এক্টিভ • লোকেচন লাইভ")
            fleetStateTv.setTextColor(accentGold)
            speakText(ctx, swSoundTts.isChecked, tr("Engine activated, live location is on", "इंजन चालू हो गया है, लाइव लोकेशन ऑन है", "ইঞ্জিন চালু হৈছে, লাইভ লোকেচন অন আছে"))
            Toast.makeText(ctx, tr("Engine Activated", "इंजन चालू", "ইঞ্জিন চালু হ'ল"), Toast.LENGTH_SHORT).show()
        }

        val autoClickerBtn = makeStyledButton(
            ctx,
            if (isAutoClickerEnabled) tr("⚡ AUTO CLICKER\nON", "⚡ ऑटो क्लिकर\nचालू", "⚡ অটো ক্লিকাৰ\nচালু")
            else tr("⚡ AUTO CLICKER\nOFF", "⚡ ऑटो क्लिकर\nबंद", "⚡ অটো ক্লিকাৰ\nবন্ধ"),
            if (isAutoClickerEnabled) accentGreen else cardElevated
        ).apply {
            setOnClickListener {
                if (!isEngineActivated) {
                    Toast.makeText(
                        ctx,
                        tr("Open ⋮ on top to Activate Engine first", "पहले ऊपर ⋮ से इंजन एक्टिव करें", "প্ৰথমে ওপৰৰ ⋮ ৰ পৰা ইঞ্জিন এক্টিভ কৰক"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                if (!isAccessibilityEnabledForThisApp(ctx)) {
                    isAutoClickerEnabled = false
                    prefs.edit().putBoolean("auto_accept_live", false).apply()
                    text = tr("⚡ AUTO CLICKER\nOFF", "⚡ ऑटो क्लिकर\nबंद", "⚡ অটো ক্লিকাৰ\nবন্ধ")
                    background = make3dPill(cardElevated, accentGold, 14f)
                    openAccessibilityScreen(ctx)
                    return@setOnClickListener
                }
                isAutoClickerEnabled = !isAutoClickerEnabled
                prefs.edit().putBoolean("auto_accept_live", isAutoClickerEnabled).apply()
                if (isAutoClickerEnabled) {
                    text = tr("⚡ AUTO CLICKER\nON", "⚡ ऑटो क्लिकर\nचालू", "⚡ অটো ক্লিকাৰ\nচালু")
                    background = make3dPill(accentGreen, accentGold, 14f)
                    fleetStateTv.text = tr("✅ Active • Multi-Tap ON", "✅ सक्रिय • मल्टी-टैप चालू", "✅ সক্ৰিয় • মাল্টি-টেপ চালু")
                    fleetStateTv.setTextColor(accentGreenBright)
                    showFloatingBubbleOverlay(ctx, syncDashboardFromPrefs)
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Auto clicker", "ऑटो क्लिकर", "অটো ক্লিকাৰ"), true)
                } else {
                    text = tr("⚡ AUTO CLICKER\nOFF", "⚡ ऑटो क्लिकर\nबंद", "⚡ অটো ক্লিকাৰ\nবন্ধ")
                    background = make3dPill(cardElevated, accentGold, 14f)
                    fleetStateTv.text = tr("⏸️ Activated • Auto Clicker OFF", "⏸️ एक्टिव • ऑटो क्लिकर बंद", "⏸️ এক্টিভ • অটো ক্লিকাৰ বন্ধ")
                    fleetStateTv.setTextColor(accentGold)
                    removeFloatingOverlay(ctx)
                    prefs.edit().putBoolean("floating_overlay_active", false).apply()
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Auto clicker", "ऑटो क्लिकर", "অটো ক্লিকাৰ"), false)
                }
                syncDashboardFromPrefs()
            }
        }

        riderDotsBtn.setOnClickListener {
            val popup = PopupMenu(ctx, riderDotsBtn)
            val actLabel = if (isEngineActivated) {
                tr("⏹️ Deactivate Engine", "⏹️ इंजन बंद करें", "⏹️ ইঞ্জিন বন্ধ কৰক")
            } else {
                tr("▶️ Activate Engine", "▶️ इंजन चालू करें", "▶️ ইঞ্জিন চালু কৰক")
            }
            val floatLabel = if (floatingBubbleView != null) {
                tr("🫧 Hide Multi-Tap Bar", "🫧 मल्टी-टैप बार छुपाएं", "🫧 মাল্টি-টেপ বাৰ লুকাওক")
            } else {
                tr("🫧 Show Multi-Tap Bar", "🫧 मल्टी-टैप बार दिखाएं", "🫧 মাল্টি-টেপ বাৰ দেখুৱাওক")
            }
            val galleryTapLabel = "🖼️ Gallery / Photo / Video Tap"
            val presetLabel = "⚡ Monitor & Quick Presets"
            val noteStatsLabel = "📝 Route Note & Tap Counter"
            val accLabel = tr("♿ Downloaded Apps Accessibility", "♿ डाउनलोड ऐप एक्सेसिबिलिटी", "♿ ডাউনলোড এপ এক্সেচিবিলিটি")
            val batLabel = tr("🔋 Battery Settings", "🔋 बैटरी सेटिंग्स", "🔋 বেটাৰী ছেটিংছ")
            val setLabel = tr("⚙️ Settings", "⚙️ सेटिंग्स", "⚙️ ছেটিংছ")
            val langLabel = tr("🌐 Language", "🌐 भाषा", "🌐 ভাষা")
            val chatLabel = tr("💬 Live Chat", "💬 लाइव चैट", "💬 লাইভ চেট")
            val linksLabel = tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ")
            val aboutLabel = "ℹ️ About"
            val newUpdateLabel = "🔄 App New Update"

            popup.menu.add(actLabel)
            popup.menu.add(floatLabel)
            popup.menu.add(galleryTapLabel)
            popup.menu.add(presetLabel)
            popup.menu.add(noteStatsLabel)
            popup.menu.add(accLabel)
            popup.menu.add(batLabel)
            popup.menu.add(setLabel)
            popup.menu.add(langLabel)
            popup.menu.add(chatLabel)
            popup.menu.add(linksLabel)
            popup.menu.add(aboutLabel)
            if (shouldShowUpdateOptionToRider()) {
                popup.menu.add(newUpdateLabel)
            }

            popup.setOnMenuItemClickListener { item ->
                when (item.title.toString()) {
                    actLabel -> {
                        if (!isEngineActivated) {
                            requireLocationAndGpsForEngine(ctx) { activateEngineNow() }
                        } else {
                            isEngineActivated = false
                            isAutoClickerEnabled = false
                            prefs.edit()
                                .putBoolean("engine_activated_live", false)
                                .putBoolean("auto_accept_live", false)
                                .putBoolean("floating_overlay_active", false)
                                .apply()
                            stopLocationLoop()
                            removeFloatingOverlay(ctx)
                            autoClickerBtn.text = tr("⚡ AUTO CLICKER\nOFF", "⚡ ऑटो क्लिकर\nबंद", "⚡ অটো ক্লিকাৰ\nবন্ধ")
                            autoClickerBtn.background = make3dPill(cardElevated, accentGold, 14f)
                            fleetStateTv.text = tr("⏸️ Standby (Deactivated)", "⏸️ स्टैंडबाय", "⏸️ ষ্টেণ্ডবাই")
                            fleetStateTv.setTextColor(Color.parseColor("#F87171"))
                            speakText(ctx, swSoundTts.isChecked, tr("Engine deactivated", "इंजन बंद हो गया है", "ইঞ্জিন বন্ধ হৈছে"))
                        }
                    }
                    floatLabel -> {
                        if (floatingBubbleView != null) {
                            removeFloatingOverlay(ctx)
                            prefs.edit().putBoolean("floating_overlay_active", false).apply()
                        } else {
                            showFloatingBubbleOverlay(ctx, syncDashboardFromPrefs)
                        }
                        syncDashboardFromPrefs()
                    }
                    galleryTapLabel -> openGalleryMediaTapDialog(ctx) {
                        dotsCountEt.setText(prefs.getInt("rider_dot_count", riderDotsCount).toString())
                        syncDashboardFromPrefs()
                    }
                    presetLabel -> openQuickStatusAndPresetsDialog(ctx, riderId) {
                        dotsCountEt.setText(prefs.getInt("rider_dot_count", riderDotsCount).toString())
                        refreshRulesSummary()
                        syncDashboardFromPrefs()
                    }
                    noteStatsLabel -> openRiderNoteAndTapStatsDialog(ctx, riderId) {
                        refreshRulesSummary()
                        updateHealthBanner()
                    }
                    accLabel -> openAccessibilityScreen(ctx)
                    batLabel -> openBatterySettingsScreen(ctx)
                    setLabel -> openRiderSettingsDialog(
                        ctx, riderId, pickupEt, swPickupLimit, dropEt, swDropLimit,
                        amountEt, swFareLimit, swAiHelp, swOnlyOlaRapido, swSoundTts, swAutoClicker, swScreenshot, savePrefsAction
                    )
                    langLabel -> openLanguageSelectionDialog(ctx) {
                        gpsUiHandler.removeCallbacks(gpsUiRunnable)
                        showRiderDashboard(ctx, riderId, riderName)
                    }
                    chatLabel -> openRiderLiveChatDialog(ctx, riderId, riderName)
                    linksLabel -> openRiderLinksDialog(ctx)
                    aboutLabel -> openAboutSectionDialog(ctx)
                    newUpdateLabel -> handleRiderAppNewUpdateClick(ctx, swSoundTts.isChecked)
                }
                true
            }
            popup.show()
        }

        fleetRow.addView(fleetLeft)
        fleetRow.addView(autoClickerBtn)
        fleetCard.addView(fleetRow)
        homeLayout.addView(fleetCard)

        val shareLocationBtn = makeStyledButton(
            ctx,
            tr("📍 SHARE LIVE LOCATION", "📍 लाइव लोकेशन शेयर करें", "📍 লাইভ লোকেচন শ্বেয়াৰ কৰক"),
            accentTeal
        ).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener { shareRiderLiveLocationWithFamily(ctx, riderName, riderId) }
        }

        val parcelToggleBtn = makeStyledButton(
            ctx,
            if (isParcelModeOn) {
                tr("📦 PARCEL: ON (Parcel Only)", "📦 पार्सल: ON (केवल पार्सल)", "📦 পাৰ্চেল: ON (কেৱল পাৰ্চেল)")
            } else {
                tr("📦 PARCEL: OFF", "📦 पार्सल: OFF", "📦 পাৰ্চেল: OFF")
            },
            if (isParcelModeOn) accentGreen else accentPurple
        ).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener {
                isParcelModeOn = !isParcelModeOn
                prefs.edit().putBoolean("parcel_mode_on", isParcelModeOn).apply()
                if (isParcelModeOn) {
                    text = tr("📦 PARCEL: ON (Parcel Only)", "📦 पार्सल: ON (केवल पार्सल)", "📦 পাৰ্চেল: ON (কেৱল পাৰ্চেল)")
                    background = make3dPill(accentGreen, accentGold, 16f)
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Parcel mode", "पार्सल मोड", "পাৰ্চেল মোড"), true)
                } else {
                    text = tr("📦 PARCEL: OFF", "📦 पार्सल: OFF", "📦 পাৰ্চেল: OFF")
                    background = make3dPill(accentPurple, accentGold, 16f)
                    speakSwitchState(ctx, swSoundTts.isChecked, tr("Parcel mode", "पार्सल मोड", "পাৰ্চেল মোড"), false)
                }
            }
        }

        val row1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        row1.addView(shareLocationBtn)
        row1.addView(parcelToggleBtn)
        homeLayout.addView(row1)

        lateinit var gameModeBtn: Button
        gameModeBtn = makeStyledButton(
            ctx,
            if (gameSingleTapMode) {
                "🎮 GAME 1-TAP: ON (Pickup/Drop/Fare OFF)"
            } else {
                "🎮 GAME / SINGLE-TAP MODE: OFF"
            },
            if (gameSingleTapMode) accentGreen else cardElevated
        ).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
            setOnClickListener {
                gameSingleTapMode = !gameSingleTapMode
                if (gameSingleTapMode) {
                    swPickupLimit.isChecked = false
                    swDropLimit.isChecked = false
                    swFareLimit.isChecked = false
                    dotsCountEt.setText("1")
                    prefs.edit()
                        .putBoolean("game_single_tap_mode", true)
                        .putBoolean("pickup_limit_on", false)
                        .putBoolean("drop_limit_on", false)
                        .putBoolean("fare_limit_on", false)
                        .putInt("rider_dot_count", 1)
                        .apply()
                    gameModeBtn.text = "🎮 GAME 1-TAP: ON (Pickup/Drop/Fare OFF)"
                    gameModeBtn.background = make3dPill(accentGreen, accentGold, 16f)
                    Toast.makeText(ctx, "Game Single-Tap Mode ON • Pickup, Drop & Fare OFF", Toast.LENGTH_LONG).show()
                    speakText(ctx, swSoundTts.isChecked, "गेम सिंगल टैप मोड चालू है, पिकअप, ड्रॉप और किराया बंद हैं")
                } else {
                    prefs.edit().putBoolean("game_single_tap_mode", false).apply()
                    gameModeBtn.text = "🎮 GAME / SINGLE-TAP MODE: OFF"
                    gameModeBtn.background = make3dPill(cardElevated, accentGold, 16f)
                    Toast.makeText(ctx, "Game Single-Tap Mode OFF", Toast.LENGTH_SHORT).show()
                }
                refreshRulesSummary()
                syncDashboardFromPrefs()
            }
        }
        homeLayout.addView(gameModeBtn)

        val speedRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        val speeds = listOf("🐢 Slow (900ms)" to 900L, "⚡ Normal (450ms)" to 450L, "🚀 Fast (180ms)" to 180L)
        speeds.forEachIndexed { idx, (lbl, ms) ->
            speedRow.addView(makeStyledButton(ctx, lbl, if (tapSpeedMs == ms) accentBlue else cardElevated).apply {
                textSize = 10f
                setPadding(8, 10, 8, 10)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = 4
                }
                setOnClickListener {
                    tapSpeedMs = ms
                    prefs.edit().putLong("repeat_tap_interval_ms", ms).apply()
                    syncDashboardFromPrefs()
                    showInScreenSideTokenPanel(
                        ctx = ctx,
                        parentContainer = frame,
                        initialDots = prefs.getInt("rider_dot_count", riderDotsCount),
                        maxDots = prefs.getInt("admin_max_dots", maxAllowed)
                    ) { newD ->
                        dotsCountEt.setText(newD.toString())
                        syncDashboardFromPrefs()
                    }
                    Toast.makeText(ctx, "Tap interval set to ${ms}ms", Toast.LENGTH_SHORT).show()
                }
            })
        }
        homeLayout.addView(speedRow)

        val rulesCard = makeCard(ctx, cardDark, borderSlate)
        rulesCard.addView(TextView(ctx).apply {
            text = tr("🎯 Rider Ride Rules (On/Off Per Filter)", "🎯 राइडर नियम (हर फ़िल्टर On/Off)", "🎯 ৰাইডাৰ নিয়ম (প্ৰতিটো ফিল্টাৰ On/Off)")
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 6)
        })
        rulesCard.addView(rulesSummaryTv)

        val quickRuleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }

        val openRideModeBtn = makeStyledButton(ctx, "⚡ Open Ride Mode", cardElevated).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 6
            }
            setOnClickListener {
                swPickupLimit.isChecked = false
                swDropLimit.isChecked = false
                swFareLimit.isChecked = false
                refreshRulesSummary()
                prefs.edit()
                    .putBoolean("pickup_limit_on", false)
                    .putBoolean("drop_limit_on", false)
                    .putBoolean("fare_limit_on", false)
                    .apply()
                Toast.makeText(ctx, "Open Ride Mode • सभी दूरी/किराया सीमाएँ (Pickup, Drop, Fare) OFF", Toast.LENGTH_LONG).show()
                speakText(ctx, swSoundTts.isChecked, "सभी दूरी/किराया सीमाएँ (Pickup, Drop, Fare) OFF")
            }
        }
        quickRuleRow.addView(openRideModeBtn)

        lateinit var aiHelpMicBtn: Button
        fun refreshAiButtonLabel() {
            val left = getAiQuestionsRemainingToday(ctx, riderId)
            aiHelpMicBtn.text = tr("🎙️ AI HELP ($left/3)", "🎙️ AI मदद ($left/3)", "🎙️ AI সহায় ($left/3)")
        }

        aiHelpMicBtn = makeStyledButton(ctx, "🎙️ AI HELP (${getAiQuestionsRemainingToday(ctx, riderId)}/3)", accentBlue).apply {
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 6
            }
            setOnClickListener {
                handleAiVoiceHelpClick(ctx, riderId, swAiHelp.isChecked, swSoundTts.isChecked) {
                    refreshAiButtonLabel()
                }
            }
        }
        quickRuleRow.addView(aiHelpMicBtn)
        rulesCard.addView(quickRuleRow)

        fun buildInlineEditableRuleRow(
            iconAndTitle: String,
            valueInput: EditText,
            statusBadge: TextView,
            toggleSwitch: Switch
        ): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = make3dPill(cardElevated, borderSlate, 12f)
                setPadding(12, 8, 10, 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
                addView(TextView(ctx).apply {
                    text = iconAndTitle
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        rightMargin = 6
                    }
                })
                addView(valueInput)
                addView(statusBadge)
                addView(toggleSwitch)
            }
        }

        fun buildGlowingFeatureRow(
            iconAndTitle: String,
            glowIcon: GlowingFeatureIcon,
            statusBadge: TextView,
            toggleSwitch: Switch
        ): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = make3dPill(cardElevated, Color.parseColor(glowIcon.accentHex), 12f)
                setPadding(12, 8, 10, 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
                addView(TextView(ctx).apply {
                    text = iconAndTitle
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(textWhite)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        rightMargin = 6
                    }
                })
                addView(ImageView(ctx).apply {
                    setImageDrawable(createGlowingFeatureDrawable(glowIcon))
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { rightMargin = 8 }
                })
                addView(statusBadge)
                addView(toggleSwitch)
            }
        }

        rulesCard.addView(buildInlineEditableRuleRow(tr("📍 Pickup (Km)", "📍 पिकअप (किमी)", "📍 পিকআপ (কিঃমিঃ)"), pickupEt, badgePickup, swPickupLimit))
        rulesCard.addView(buildInlineEditableRuleRow(tr("🏁 Drop / Trip (Km)", "🏁 ड्रॉप / ट्रिप (किमी)", "🏁 ড্ৰপ (কিঃমিঃ)"), dropEt, badgeDrop, swDropLimit))
        rulesCard.addView(buildInlineEditableRuleRow(tr("💰 Fare / Max (₹)", "💰 किराया / मैक्स (₹)", "💰 ভাড়া / মেক্স (₹)"), amountEt, badgeFare, swFareLimit))

        val dotsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = make3dPill(cardElevated, accentGold, 12f)
            setPadding(12, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
            addView(TextView(ctx).apply {
                text = "🎯 Active Dots (1–$maxAllowed)"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = 6
                }
            })
            addView(dotsCountEt)
        }
        rulesCard.addView(dotsRow)

        rulesCard.addView(buildGlowingFeatureRow(tr("🤖 AI Help", "🤖 AI हेल्प", "🤖 AI সহায়"), GlowingFeatureIcon.AI_HELP, badgeAiHelp, swAiHelp))
        rulesCard.addView(buildGlowingFeatureRow(tr("⚡ Only Ola / Rapido", "⚡ केवल Ola / Rapido", "⚡ কেৱল Ola / Rapido"), GlowingFeatureIcon.OLA_RAPIDO, badgeOlaRapido, swOnlyOlaRapido))
        rulesCard.addView(buildGlowingFeatureRow(tr("🔊 Play Sound / TTS", "🔊 आवाज़ / TTS चलाएं", "🔊 আৱাজ / TTS চলাওক"), GlowingFeatureIcon.SOUND_TTS, badgeSoundTts, swSoundTts))
        rulesCard.addView(buildGlowingFeatureRow(tr("🎯 Auto Clicker", "🎯 ऑटो क्लिकर", "🎯 অটো ক্লিকাৰ"), GlowingFeatureIcon.AUTO_ACCEPT, badgeAutoClicker, swAutoClicker))
        rulesCard.addView(buildGlowingFeatureRow(tr("📸 Screenshot Save to Gallery", "📸 स्क्रीनशॉट गैलरी में सेव करें", "📸 স্ক্ৰীণশ্বট গেলাৰীত ছেভ কৰক"), GlowingFeatureIcon.SCREENSHOT, badgeScreenshot, swScreenshot))

        rulesCard.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, 4) })
        rulesCard.addView(makeStyledButton(
            ctx,
            tr("💾 SAVE RIDER PREFERENCES", "💾 राइडर सेटिंग्स सेव करें", "💾 ৰাইডাৰ ছেটিংছ ছেভ কৰক"),
            accentGreen
        ).apply { setOnClickListener { savePrefsAction() } })
        homeLayout.addView(rulesCard)

        homeLayout.addView(buildCompactSocialLinksCard(ctx))

        homeScroll.addView(homeLayout)
        frame.addView(homeScroll)
        root.addView(frame)

        setContentView(root)
    }

    private fun buildCompactSocialLinksCard(ctx: Context): LinearLayout {
        val linksCard = makeCard(ctx, cardDark, borderSlate)
        linksCard.addView(TextView(ctx).apply {
            text = tr("📱 Social Links", "📱 सोशल लिंक्स", "📱 ছ'চিয়েল লিংকসমূহ")
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textWhite)
            setPadding(0, 0, 0, 8)
        })

        val rowA = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }
        rowA.addView(makeSmallSocialBtn(ctx, "facebook", fbUrl, SocialPlatformIcon.FACEBOOK, 6))
        rowA.addView(makeSmallSocialBtn(ctx, "whatsapp", waUrl, SocialPlatformIcon.WHATSAPP, 0))
        linksCard.addView(rowA)

        val rowB = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        rowB.addView(makeSmallSocialBtn(ctx, "telegram", tgUrl.ifBlank { "https://t.me/captain_smart_pro" }, SocialPlatformIcon.TELEGRAM, 6))
        rowB.addView(makeSmallSocialBtn(ctx, "youtube", ytUrl, SocialPlatformIcon.YOUTUBE, 0))
        linksCard.addView(rowB)

        return linksCard
    }

    private fun makeSmallSocialBtn(
        ctx: Context,
        name: String,
        url: String,
        iconType: SocialPlatformIcon,
        rightMarginPx: Int
    ): LinearLayout {
        val hasLink = url.isNotBlank()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = make3dPill(cardElevated, borderSlate, 10f)
            setPadding(10, 8, 10, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(ImageView(ctx).apply {
                setImageDrawable(createSocialIconDrawable(iconType))
                layoutParams = LinearLayout.LayoutParams(36, 36).apply { rightMargin = 8 }
            })
            addView(TextView(ctx).apply {
                text = if (hasLink) "$name • link" else "$name • not set"
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (hasLink) textWhite else textMuted)
            })
            setOnClickListener {
                if (hasLink) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    catch (_: Exception) { Toast.makeText(ctx, "Invalid $name link", Toast.LENGTH_SHORT).show() }
                } else {
                    Toast.makeText(ctx, "$name link not set", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun makeClickableMetricBox(
        ctx: Context,
        title: String,
        valueTv: TextView,
        subLabel: String,
        bgColor: Int,
        strokeColor: Int,
        rightMarginPx: Int,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgColor, strokeColor, 16f)
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(TextView(ctx).apply {
                text = title
                textSize = 11f
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(valueTv.apply { setPadding(0, 4, 0, 2) })
            addView(TextView(ctx).apply {
                text = subLabel
                textSize = 10f
                setTextColor(accentGold)
                gravity = Gravity.CENTER
            })
            setOnClickListener { onClick() }
        }
    }

    private fun makeMetricCard(
        ctx: Context,
        title: String,
        value: String,
        delta: String,
        bgColor: Int,
        strokeColor: Int,
        rightMarginPx: Int
    ): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = make3dPill(bgColor, strokeColor, 16f)
            setPadding(10, 14, 10, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = rightMarginPx
            }
            addView(TextView(ctx).apply {
                text = title
                textSize = 11f
                setTextColor(textWhite)
                gravity = Gravity.CENTER
            })
            addView(TextView(ctx).apply {
                text = value
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textWhite)
                gravity = Gravity.CENTER
                setPadding(0, 4, 0, 2)
            })
            addView(TextView(ctx).apply {
                text = delta
                textSize = 10f
                setTextColor(accentGold)
                gravity = Gravity.CENTER
            })
        }
    }

    private fun speakText(ctx: Context, enabled: Boolean, message: String, onDone: (() -> Unit)? = null) {
        if (!enabled) {
            onDone?.invoke()
            return
        }
        onNextTtsDone = onDone
        if (ttsReady && tts != null) {
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "csp_tts")
            }
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, params, "csp_tts")
        } else {
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
            val cb = onNextTtsDone
            onNextTtsDone = null
            cb?.invoke()
        }
    }

    override fun onDestroy() {
        onResumeRefreshCallback = null
        stopLocationLoop()
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun makeStyledInput(ctx: Context, defVal: String, hintVal: String): EditText {
        return EditText(ctx).apply {
            setText(defVal)
            hint = hintVal
            setTextColor(textWhite)
            setHintTextColor(textMuted)
            textSize = 14f
            background = make3dPill(cardElevated, borderSlate, 14f)
            setPadding(16, 12, 16, 12)
        }
    }

    private fun makeStyledButton(ctx: Context, label: String, bgColor: Int): Button {
        return Button(ctx).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = make3dPill(bgColor, accentGold, 16f)
            setPadding(16, 14, 16, 14)
        }
    }

    private fun makeCard(ctx: Context, fillColor: Int, strokeColor: Int): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = make3dPill(fillColor, strokeColor, 18f)
            setPadding(18, 18, 18, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
    }

    private fun make3dPill(fillColor: Int, strokeColor: Int, radius: Float): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                lightenColor(fillColor, 0.14f),
                fillColor,
                darkenColor(fillColor, 0.18f)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setStroke(3, strokeColor)
        }
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * (1f - factor)).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * (1f - factor)).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun generateQrMatrix(seedText: String): Bitmap {
        val size = 21
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val seed = seedText.hashCode()
        for (y in 0 until size) {
            for (x in 0 until size) {
                val isFinder = (x < 5 && y < 5) || (x >= size - 5 && y < 5) || (x < 5 && y >= size - 5)
                val isDark = if (isFinder) {
                    x == 0 || x == 4 || y == 0 || y == 4 || (x in 1..3 && y in 1..3)
                } else {
                    (((x * 31 + y * 17) xor seed) and 1) == 0
                }
                bmp.setPixel(x, y, if (isDark) Color.BLACK else Color.WHITE)
            }
        }
        return Bitmap.createScaledBitmap(bmp, 320, 320, false)
    }

    inner class RideAutoAcceptService : AccessibilityService() {
        private var lastAutoClickMs = 0L
        private val retryHandler = Handler(Looper.getMainLooper())
        private var isRepeatLoopActive = false

        private val repeatTapRunnable = object : Runnable {
            override fun run() {
                val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                val active = prefs.getBoolean("engine_activated_live", false) &&
                    prefs.getBoolean("auto_accept_live", false)
                if (!active) {
                    isRepeatLoopActive = false
                    return
                }
                isRepeatLoopActive = true
                val singleTapGameMode = prefs.getBoolean("game_single_tap_mode", false)
                val intervalMs = prefs.getLong("repeat_tap_interval_ms", 450L).coerceIn(120L, 2500L)
                val root = rootInActiveWindow

                if (!singleTapGameMode && root != null) {
                    val target = findAcceptButton(root)
                    if (target != null) {
                        clickTargetOrClickableParent(target) {
                            onAcceptedActionDone(prefs)
                        }
                    }
                }
                tryConfiguredDotsAndSlide(root, prefs, repeatTapMode = true)
                retryHandler.postDelayed(this, intervalMs)
            }
        }

        override fun onServiceConnected() {
            super.onServiceConnected()
            getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("acc_service_connected", true)
                .apply()
        }

        private fun captureOrderScreenshotToGallery(prefs: android.content.SharedPreferences) {
            if (!prefs.getBoolean("screenshot_gallery_on", true)) return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
            try {
                val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    exec,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            try {
                                val hwBuf = screenshot.hardwareBuffer
                                val colorSpace = screenshot.colorSpace
                                val bmp = Bitmap.wrapHardwareBuffer(hwBuf, colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBuf.close()
                                if (bmp != null) {
                                    saveBitmapToGallery(applicationContext, bmp, "OrderAccept")
                                }
                            } catch (_: Exception) {
                            } finally {
                                exec.shutdown()
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            exec.shutdown()
                        }
                    }
                )
            } catch (_: Exception) {
            }
        }

        private fun onAcceptedActionDone(prefs: android.content.SharedPreferences) {
            Handler(Looper.getMainLooper()).post {
                captureOrderScreenshotToGallery(prefs)
                val count = prefs.getInt("auto_accepted_count", 0) + 1
                prefs.edit().putInt("auto_accepted_count", count).apply()
                if (prefs.getBoolean("sound_tts_on", true)) {
                    speakText(applicationContext, true, "ऑटो क्लिकर सक्रिय")
                }
            }
        }

        private fun dispatchTapAtPoint(x: Float, y: Float, onCompletedAction: (() -> Unit)? = null): Boolean {
            return try {
                if (x <= 0f || y <= 0f) return false
                val path = Path().apply {
                    moveTo(x, y)
                    lineTo(x + 2f, y)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, 50L)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            onCompletedAction?.invoke()
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                        }
                    },
                    null
                )
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun dispatchRightToLeftSlide(startX: Float, endX: Float, y: Float): Boolean {
            return try {
                if (startX <= endX || y <= 0f) return false
                val path = Path().apply {
                    moveTo(startX, y)
                    lineTo(endX, y)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, 110L)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                dispatchGesture(gesture, null, null)
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun tryConfiguredDotsAndSlide(
            root: AccessibilityNodeInfo?,
            prefs: android.content.SharedPreferences,
            repeatTapMode: Boolean = false
        ): Boolean {
            val dm = resources.displayMetrics
            val w = dm.widthPixels
            val h = dm.heightPixels
            if (w <= 0 || h <= 0) return false

            val singleTapGameMode = prefs.getBoolean("game_single_tap_mode", false)
            val maxDots = prefs.getInt("admin_max_dots", adminMaxDotsAllowed).coerceAtLeast(1)
            val activeDots = if (singleTapGameMode) {
                1
            } else {
                prefs.getInt("rider_dot_count", minOf(5, maxDots)).coerceIn(1, maxDots)
            }
            val slideOn = !singleTapGameMode && prefs.getBoolean("auto_slide_enabled_global", autoSlideEnabledGlobal)

            val xRatios = listOf(0.65f, 0.56f, 0.72f, 0.48f, 0.62f)
            val yRatios = listOf(0.565f, 0.39f, 0.65f, 0.48f, 0.72f)

            var anyDispatched = false
            for (i in 0 until activeDots) {
                val defX = ((w * xRatios[i % xRatios.size]) - 44f).toInt().coerceAtLeast(0)
                val defY = ((h * yRatios[i % yRatios.size]) - 44f).toInt().coerceAtLeast(0)
                val x = (prefs.getInt("dot_x_$i", defX) + 44).toFloat()
                val y = (prefs.getInt("dot_y_$i", defY) + 44).toFloat()

                val delayMs = if (singleTapGameMode) 0L else (i * 55L)
                val isPrimary = i == 0 && !repeatTapMode && !singleTapGameMode
                val actionToRun: (() -> Unit)? = if (isPrimary) {
                    { onAcceptedActionDone(prefs) }
                } else {
                    null
                }
                if (delayMs == 0L) {
                    if (dispatchTapAtPoint(x, y, actionToRun)) {
                        anyDispatched = true
                    }
                } else {
                    retryHandler.postDelayed({
                        dispatchTapAtPoint(x, y, actionToRun)
                    }, delayMs)
                }
            }

            if (slideOn && !repeatTapMode) {
                val slideY = h * 0.565f
                val okSlide = dispatchRightToLeftSlide(w * 0.82f, w * 0.35f, slideY)
                anyDispatched = anyDispatched || okSlide
            }

            return anyDispatched || containsOrderCardHint(root)
        }

        private fun containsOrderCardHint(node: AccessibilityNodeInfo?): Boolean {
            if (node == null) return false
            val txt = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase(Locale.US)
            if (txt.contains("km") || txt.contains("₹") || txt.contains("bike") || txt.contains("order") ||
                txt.contains("cash") || txt.contains("rapido") || txt.contains("एक्सेप्ट") || txt.contains("स्वीकार")
            ) {
                return true
            }
            for (i in 0 until node.childCount) {
                if (containsOrderCardHint(node.getChild(i))) return true
            }
            return false
        }

        override fun onAccessibilityEvent(event: AccessibilityEvent?) {
            if (event == null) return
            val pkg = event.packageName?.toString() ?: return
            if (pkg == packageName) return

            val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            val active = prefs.getBoolean("engine_activated_live", false) &&
                prefs.getBoolean("auto_accept_live", false)
            if (!active) return

            if (!isRepeatLoopActive) {
                retryHandler.post(repeatTapRunnable)
            }

            val now = System.currentTimeMillis()
            if (now - lastAutoClickMs < 600L) return

            val root = rootInActiveWindow ?: return
            val target = findAcceptButton(root)

            lastAutoClickMs = now
            val dispatched = if (target != null) {
                clickTargetOrClickableParent(target) {
                    onAcceptedActionDone(prefs)
                }
            } else {
                tryConfiguredDotsAndSlide(root, prefs, repeatTapMode = false)
            }

            if (!dispatched) {
                lastAutoClickMs = 0L
            }
        }

        private fun performGestureClickAtNode(node: AccessibilityNodeInfo, onSuccess: () -> Unit): Boolean {
            return try {
                var targetForBounds: AccessibilityNodeInfo? = node
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if ((rect.width() <= 0 || rect.height() <= 0) && node.parent != null) {
                    node.parent?.getBoundsInScreen(rect)
                    targetForBounds = node.parent
                }
                if (targetForBounds == null || rect.width() <= 0 || rect.height() <= 0) return false

                val cx = rect.exactCenterX()
                val cy = rect.exactCenterY()
                val ok = dispatchTapAtPoint(cx, cy, onSuccess)
                if (ok) {
                    retryHandler.postDelayed({
                        dispatchTapAtPoint(cx + 8f, cy, null)
                    }, 220L)
                }
                ok
            } catch (_: Exception) {
                false
            }
        }

        private fun clickTargetOrClickableParent(node: AccessibilityNodeInfo, onSuccess: () -> Unit): Boolean {
            var current: AccessibilityNodeInfo? = node
            var depth = 0
            while (current != null && depth < 5) {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    onClickSuccess(onSuccess)
                    return true
                }
                current = current.parent
                depth++
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                onClickSuccess(onSuccess)
                return true
            }
            return performGestureClickAtNode(node, onSuccess)
        }

        private fun onClickSuccess(action: () -> Unit) {
            Handler(Looper.getMainLooper()).post { action() }
        }

        private fun isAcceptLabel(label: String): Boolean {
            if (label.isBlank()) return false
            if (label.contains("accepted") || label.contains("auto accept")) return false
            return label.contains("accept") ||
                label.contains("confirm order") ||
                label.contains("एक्सेप्ट") ||
                label.contains("स्वीकार")
        }

        private fun findAcceptButton(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            val label = "${node.text ?: ""} ${node.contentDescription ?: ""}".trim().lowercase(Locale.US)
            if (node.isVisibleToUser && isAcceptLabel(label)) {
                return node
            }
            for (i in 0 until node.childCount) {
                val found = findAcceptButton(node.getChild(i))
                if (found != null) return found
            }
            return null
        }

        override fun onInterrupt() {
            isRepeatLoopActive = false
            retryHandler.removeCallbacks(repeatTapRunnable)
        }

        override fun onUnbind(intent: Intent?): Boolean {
            isRepeatLoopActive = false
            retryHandler.removeCallbacksAndMessages(null)
            getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("acc_service_connected", false)
                .apply()
            return super.onUnbind(intent)
        }
    }
}
