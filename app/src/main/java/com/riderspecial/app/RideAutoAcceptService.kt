package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import java.util.concurrent.Executors

class RideAutoAcceptService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: RideAutoAcceptService? = null

        fun isServiceRunning(): Boolean = instance != null
    }

    private var serviceTts: TextToSpeech? = null
    private var serviceTtsReady = false
    private var lastClickTimestamp = 0L
    private var lastPulseWriteMs = 0L
    private var lastEventScanMs = 0L

    private val dotLoopHandler = Handler(Looper.getMainLooper())
    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var isDotLoopRunning = false

    private val targetPackages = setOf(
        "com.rapido.rider",
        "com.olacabs.oladriver",
        "com.ubercab.driver",
        "com.zomato.delivery",
        "in.swiggy.deliveryapp"
    )

    private val dotTapLoopRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            val engineOn = prefs.getBoolean("engine_activated_live", false)
            val autoAcceptOn = prefs.getBoolean("auto_accept_live", false)
            if (!engineOn || !autoAcceptOn) {
                isDotLoopRunning = false
                dotLoopHandler.removeCallbacks(this)
                return
            }
            isDotLoopRunning = true

            val speedMs = prefs.getLong("repeat_tap_interval_ms", 450L).coerceIn(140L, 2500L)
            val gameAlwaysMode = prefs.getBoolean("game_single_tap_mode", false)

            val root = rootInActiveWindow
            val pkg = root?.packageName?.toString().orEmpty()
            if (!gameAlwaysMode && targetPackages.contains(pkg)) {
                val accepted = tryAcceptRideOnScreen(root, prefs)
                if (!accepted) {
                    scheduleDotTapBatch(prefs)
                }
            } else {
                scheduleDotTapBatch(prefs)
            }

            dotLoopHandler.postDelayed(this, speedMs)
        }
    }

    private fun startDotLoopIfNeeded() {
        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val engineOn = prefs.getBoolean("engine_activated_live", false)
        val autoAcceptOn = prefs.getBoolean("auto_accept_live", false)
        if (!engineOn || !autoAcceptOn) {
            stopDotLoop()
            return
        }
        if (!isDotLoopRunning) {
            isDotLoopRunning = true
            dotLoopHandler.removeCallbacks(dotTapLoopRunnable)
            dotLoopHandler.post(dotTapLoopRunnable)
        }
    }

    private fun stopDotLoop() {
        isDotLoopRunning = false
        dotLoopHandler.removeCallbacks(dotTapLoopRunnable)
    }

    private fun scheduleDotTapBatch(prefs: android.content.SharedPreferences) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        if (w <= 0 || h <= 0) return

        val maxDots = prefs.getInt("admin_max_dots", 100).coerceAtLeast(1)
        val activeDots = prefs.getInt("rider_dot_count", minOf(5, maxDots)).coerceIn(1, maxDots)

        val now = System.currentTimeMillis()
        if (now - lastPulseWriteMs >= 160L) {
            lastPulseWriteMs = now
            prefs.edit().putLong("last_dot_pulse_ms", now).apply()
        }

        val xRatios = listOf(0.50f, 0.65f, 0.56f, 0.72f, 0.48f)
        val yRatios = listOf(0.45f, 0.565f, 0.39f, 0.65f, 0.48f)

        val points = ArrayList<Pair<Float, Float>>(activeDots)
        for (i in 0 until activeDots) {
            val defX = ((w * xRatios[i % xRatios.size]) - 44f).toInt().coerceAtLeast(0)
            val defY = ((h * yRatios[i % yRatios.size]) - 44f).toInt().coerceAtLeast(0)
            val cx = (prefs.getInt("dot_x_$i", defX) + 44).toFloat().coerceIn(8f, (w - 8).toFloat())
            val cy = (prefs.getInt("dot_y_$i", defY) + 44).toFloat().coerceIn(8f, (h - 8).toFloat())
            points.add(Pair(cx, cy))
        }

        gestureExecutor.execute {
            val currentPrefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            if (!currentPrefs.getBoolean("engine_activated_live", false) ||
                !currentPrefs.getBoolean("auto_accept_live", false)
            ) {
                return@execute
            }

            for ((cx, cy) in points) {
                if (!currentPrefs.getBoolean("engine_activated_live", false) ||
                    !currentPrefs.getBoolean("auto_accept_live", false)
                ) {
                    break
                }
                val path = Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx, cy)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                try {
                    dispatchGesture(gesture, null, null)
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("acc_service_connected", true)
            .apply()

        serviceTts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                val lang = prefs.getString("app_lang", "HI") ?: "HI"
                val loc = when (lang) {
                    "EN" -> Locale.US
                    "AS" -> Locale("as", "IN")
                    else -> Locale("hi", "IN")
                }
                val res = serviceTts?.setLanguage(loc)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    serviceTts?.language = Locale("hi", "IN")
                }
                serviceTts?.setSpeechRate(0.95f)
                serviceTtsReady = true
            }
        }
        startDotLoopIfNeeded()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val engineOn = prefs.getBoolean("engine_activated_live", false)
        val autoAcceptOn = prefs.getBoolean("auto_accept_live", false)
        if (!engineOn || !autoAcceptOn) {
            stopDotLoop()
            return
        }

        startDotLoopIfNeeded()

        val gameAlwaysMode = prefs.getBoolean("game_single_tap_mode", false)
        if (gameAlwaysMode) {
            return
        }

        val onlyOlaRapido = prefs.getBoolean("only_ola_rapido_on", true)
        if (onlyOlaRapido && !targetPackages.contains(pkg)) return

        val now = System.currentTimeMillis()
        if (now - lastEventScanMs < 350L) return
        lastEventScanMs = now

        val root = rootInActiveWindow ?: return
        tryAcceptRideOnScreen(root, prefs)
    }

    private fun tryAcceptRideOnScreen(
        root: AccessibilityNodeInfo?,
        prefs: android.content.SharedPreferences
    ): Boolean {
        if (root == null) return false

        val now = System.currentTimeMillis()
        if (now - lastClickTimestamp < 650L) return false

        val pickupOn = prefs.getBoolean("pickup_limit_on", true)
        val dropOn = prefs.getBoolean("drop_limit_on", false)
        val fareOn = prefs.getBoolean("fare_limit_on", true)
        val parcelOnly = prefs.getBoolean("parcel_mode_on", false)

        if (pickupOn || dropOn || fareOn || parcelOnly) {
            val allTexts = mutableListOf<String>()
            collectAllTexts(root, allTexts, 0)
            val fullScreenText = allTexts.joinToString(" ").lowercase(Locale.US)

            if (parcelOnly &&
                !fullScreenText.contains("parcel") &&
                !fullScreenText.contains("delivery") &&
                !fullScreenText.contains("courier")
            ) {
                return false
            }

            if (fareOn) {
                val minFare = prefs.getString("fare_rs", "20")?.toDoubleOrNull() ?: 20.0
                val maxFareRaw = prefs.getString("max_fare_rs", "")?.toDoubleOrNull()
                val detectedFare = extractFirstRupeeAmount(fullScreenText)
                if (detectedFare != null) {
                    if (detectedFare < minFare) return false
                    if (maxFareRaw != null && maxFareRaw > 0.0 && detectedFare > maxFareRaw) return false
                }
            }

            val distances = extractAllKmValues(fullScreenText)
            if (pickupOn && distances.isNotEmpty()) {
                val maxPickup = prefs.getString("pickup_km", "1.0")?.toDoubleOrNull() ?: 1.0
                if (distances[0] > maxPickup) return false
            }
            if (dropOn && distances.size >= 2) {
                val maxDrop = prefs.getString("drop_km", "4.0")?.toDoubleOrNull() ?: 4.0
                if (distances[1] > maxDrop) return false
            }
        }

        val acceptNode = findAcceptNode(root, 0) ?: return false
        var clicked = acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!clicked) {
            var parent = acceptNode.parent
            var steps = 0
            while (parent != null && !clicked && steps < 6) {
                if (parent.isClickable) {
                    clicked = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                parent = parent.parent
                steps++
            }
        }
        if (!clicked) {
            clicked = tapNodeCenterGesture(acceptNode)
        }

        if (clicked) {
            lastClickTimestamp = now
            val prevCount = prefs.getInt("auto_accepted_count", 0)
            prefs.edit().putInt("auto_accepted_count", prevCount + 1).apply()

            triggerAutoScreenshotIfSupported(prefs)

            val soundOn = prefs.getBoolean("sound_tts_on", true)
            if (soundOn) {
                announceOrderAccepted(prefs.getString("app_lang", "HI") ?: "HI")
            }
        }
        return clicked
    }

    private fun triggerAutoScreenshotIfSupported(prefs: android.content.SharedPreferences) {
        val screenshotEnabled = prefs.getBoolean("auto_screenshot_on", true)
        if (!screenshotEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                takeScreenshot(
                    android.view.Display.DEFAULT_DISPLAY,
                    gestureExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            try {
                                screenshot.hardwareBuffer.close()
                            } catch (_: Exception) {
                            }
                            prefs.edit().putLong("last_screenshot_ms", System.currentTimeMillis()).apply()
                        }

                        override fun onFailure(errorCode: Int) {
                            prefs.edit().putInt("last_screenshot_err", errorCode).apply()
                        }
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun announceOrderAccepted(lang: String) {
        if (!serviceTtsReady || serviceTts == null) return
        val msg = when (lang) {
            "EN" -> "New order accepted"
            "AS" -> "নতুন অৰ্ডাৰ গ্ৰহণ কৰা হৈছে"
            else -> "नया ऑर्डर एक्सेप्ट हो गया है"
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "auto_accept_voice")
        }
        serviceTts?.speak(msg, TextToSpeech.QUEUE_FLUSH, params, "auto_accept_voice")
    }

    private fun findAcceptNode(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 14) return null
        val txt = node.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val combined = "$txt $desc"

        val isAcceptMatch = (
            combined.contains("accept") ||
            combined.contains("confirm order") ||
            combined.contains("accept ride") ||
            combined.contains("accept order") ||
            combined.contains("स्वीर") ||
            combined.contains("स्वीकार") ||
            combined.contains("एक्सेप्ट")
        ) && !combined.contains("accepted") && !combined.contains("auto accept")

        if (isAcceptMatch && node.isVisibleToUser) {
            return node
        }

        val count = node.childCount.coerceAtMost(40)
        for (i in 0 until count) {
            val found = findAcceptNode(node.getChild(i), depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun tapNodeCenterGesture(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false
        val cx = rect.exactCenterX()
        val cy = rect.exactCenterY()
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx, cy)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectAllTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 14 || out.size > 120) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        val count = node.childCount.coerceAtMost(40)
        for (i in 0 until count) {
            collectAllTexts(node.getChild(i), out, depth + 1)
        }
    }

    private fun extractFirstRupeeAmount(text: String): Double? {
        val m = Regex("(?:₹|rs\\.?|inr)\\s*(\\d+(?:\\.\\d+)?)").find(text)
        return m?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun extractAllKmValues(text: String): List<Double> {
        return Regex("(\\d+(?:\\.\\d+)?)\\s*km").findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .toList()
    }

    override fun onInterrupt() {
        stopDotLoop()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopDotLoop()
        getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("acc_service_connected", false)
            .apply()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopDotLoop()
        instance = null
        try {
            gestureExecutor.shutdownNow()
        } catch (_: Exception) {
        }
        try {
            serviceTts?.stop()
            serviceTts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
