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
import android.os.PowerManager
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
    private var lastEventScanMs = 0L

    private val scanHandler = Handler(Looper.getMainLooper())
    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var isScanLoopRunning = false

    private val targetPackages = setOf(
        "com.rapido.rider",
        "com.olacabs.oladriver",
        "com.ubercab.driver",
        "com.zomato.delivery",
        "in.swiggy.deliveryapp"
    )

    private fun isDisplayInteractiveNow(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (_: Exception) {
            true
        }
    }

    private fun isAcceptAllowedNow(prefs: android.content.SharedPreferences): Boolean {
        return isDisplayInteractiveNow() &&
            prefs.getBoolean("engine_activated_live", false) &&
            prefs.getBoolean("auto_accept_live", false)
    }

    private fun collectCandidateRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val active = rootInActiveWindow
        if (active != null) roots.add(active)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val winList = windows
                if (winList != null) {
                    for (w in winList) {
                        val wRoot = w?.root
                        if (wRoot != null && roots.none { it == wRoot }) {
                            roots.add(wRoot)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return roots
    }

    private val scanLoopRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            if (!isAcceptAllowedNow(prefs)) {
                stopScanLoop()
                return
            }
            isScanLoopRunning = true

            val speedMs = prefs.getLong("repeat_tap_interval_ms", 190L).coerceIn(160L, 2500L)
            val onlyOlaRapido = prefs.getBoolean("only_ola_rapido_on", false)
            val roots = collectCandidateRoots()

            for (root in roots) {
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg.isNotEmpty() && pkg != packageName && (!onlyOlaRapido || targetPackages.contains(pkg))) {
                    if (tryAcceptRideOnScreen(root, prefs)) break
                }
            }

            if (isAcceptAllowedNow(prefs)) {
                scanHandler.postDelayed(this, speedMs)
            } else {
                stopScanLoop()
            }
        }
    }

    private fun startScanLoopIfNeeded() {
        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        if (!isAcceptAllowedNow(prefs)) {
            stopScanLoop()
            return
        }
        if (!isScanLoopRunning) {
            isScanLoopRunning = true
            scanHandler.removeCallbacks(scanLoopRunnable)
            scanHandler.post(scanLoopRunnable)
        }
    }

    private fun stopScanLoop() {
        isScanLoopRunning = false
        scanHandler.removeCallbacks(scanLoopRunnable)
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
        startScanLoopIfNeeded()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        if (!isAcceptAllowedNow(prefs)) {
            stopScanLoop()
            return
        }

        startScanLoopIfNeeded()

        val onlyOlaRapido = prefs.getBoolean("only_ola_rapido_on", false)
        if (onlyOlaRapido && !targetPackages.contains(pkg)) return

        val now = System.currentTimeMillis()
        if (now - lastEventScanMs < 120L) return
        lastEventScanMs = now

        val roots = collectCandidateRoots()
        for (root in roots) {
            val rPkg = root.packageName?.toString().orEmpty()
            if (rPkg.isNotEmpty() && rPkg != packageName && (!onlyOlaRapido || targetPackages.contains(rPkg))) {
                if (tryAcceptRideOnScreen(root, prefs)) break
            }
        }
    }

    private fun tryAcceptRideOnScreen(
        root: AccessibilityNodeInfo?,
        prefs: android.content.SharedPreferences
    ): Boolean {
        if (root == null || !isAcceptAllowedNow(prefs)) return false

        val now = System.currentTimeMillis()
        if (now - lastClickTimestamp < 650L) return false

        val acceptNode = findAcceptNode(root, 0) ?: return false

        val pickupOn = prefs.getBoolean("pickup_limit_on", false)
        val dropOn = prefs.getBoolean("drop_limit_on", false)
        val fareOn = prefs.getBoolean("fare_limit_on", false)
        val parcelOnly = prefs.getBoolean("parcel_mode_on", false)

        if (pickupOn || dropOn || fareOn || parcelOnly) {
            val allTexts = mutableListOf<String>()
            collectAllTexts(root, allTexts, 0)
            val fullScreenText = allTexts.joinToString(" ").lowercase(Locale.US)

            if (parcelOnly &&
                !fullScreenText.contains("parcel") &&
                !fullScreenText.contains("parcel order") &&
                !fullScreenText.contains("delivery") &&
                !fullScreenText.contains("courier")
            ) {
                return false
            }

            if (fareOn) {
                val minFareRequired = prefs.getString("fare_rs", "")?.trim()?.toDoubleOrNull()
                    ?: prefs.getString("max_fare_rs", "")?.trim()?.toDoubleOrNull()
                if (minFareRequired != null && minFareRequired > 0.0) {
                    val detectedFare = extractTotalFareAmount(fullScreenText)
                    if (detectedFare == null || detectedFare < minFareRequired) {
                        return false
                    }
                }
            }

            val distances = extractAllKmValues(fullScreenText)
            if (pickupOn) {
                val maxPickup = prefs.getString("pickup_km", "")?.trim()?.toDoubleOrNull()
                if (maxPickup != null && maxPickup > 0.0) {
                    if (distances.isEmpty() || distances[0] > maxPickup) {
                        return false
                    }
                }
            }
            if (dropOn) {
                val maxDrop = prefs.getString("drop_km", "")?.trim()?.toDoubleOrNull()
                if (maxDrop != null && maxDrop > 0.0) {
                    if (distances.size < 2 || distances[1] > maxDrop) {
                        return false
                    }
                }
            }
        }

        val targetClickableNode = resolveClickableTarget(acceptNode)
        var clicked = targetClickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!clicked && targetClickableNode !== acceptNode) {
            clicked = acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        if (!clicked) {
            clicked = tapNodeCenterGesture(targetClickableNode) || tapNodeCenterGesture(acceptNode)
        }

        if (clicked) {
            lastClickTimestamp = now
            val prevCount = prefs.getInt("auto_accepted_count", 0)
            prefs.edit().putInt("auto_accepted_count", prevCount + 1).apply()

            val soundOn = prefs.getBoolean("sound_tts_on", true)
            if (soundOn) {
                announceOrderAccepted(prefs.getString("app_lang", "HI") ?: "HI")
            }
        }
        return clicked
    }

    private fun resolveClickableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        if (node.isClickable) return node
        var current = node.parent
        var steps = 0
        while (current != null && steps < 4) {
            if (current.isClickable) {
                return current
            }
            current = current.parent
            steps++
        }
        return node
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
        if (node == null || depth > 10) return null
        val txt = node.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val combined = "$txt $desc".trim()

        val isAcceptMatch = combined.isNotEmpty() &&
            !combined.contains("accepted") &&
            !combined.contains("auto accept") &&
            (
                combined == "accept" ||
                    combined == "एक्सेप्ट" ||
                    combined == "स्वीकार" ||
                    combined.contains("accept ride") ||
                    combined.contains("accept order") ||
                    combined.contains("confirm order") ||
                    combined.contains("स्वीकार करें")
                )

        if (isAcceptMatch && node.isVisibleToUser) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 28 && rect.height() > 24 && rect.width() < 1400) {
                return node
            }
        }

        val count = node.childCount.coerceAtMost(25)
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
        if (rect.width() < 45 || rect.height() < 32) return false
        val cx = rect.exactCenterX()
        val cy = rect.exactCenterY()
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx, cy)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 25L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return try {
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun collectAllTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 10 || out.size > 80) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        val count = node.childCount.coerceAtMost(25)
        for (i in 0 until count) {
            collectAllTexts(node.getChild(i), out, depth + 1)
        }
    }

    private fun extractTotalFareAmount(text: String): Double? {
        val plusChain = Regex("(?:₹|rs\\.?|inr)\\s*(\\d+(?:\\.\\d+)?(?:\\s*\\+\\s*(?:₹|rs\\.?|inr)?\\s*\\d+(?:\\.\\d+)?)+)")
            .find(text)
        if (plusChain != null) {
            val parts = Regex("\\d+(?:\\.\\d+)?")
                .findAll(plusChain.value)
                .mapNotNull { it.value.toDoubleOrNull() }
                .toList()
            if (parts.isNotEmpty()) {
                return parts.sum()
            }
        }
        val single = Regex("(?:₹|rs\\.?|inr)\\s*(\\d+(?:\\.\\d+)?)").find(text)
        return single?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun extractAllKmValues(text: String): List<Double> {
        return Regex("(\\d+(?:\\.\\d+)?)\\s*km").findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .toList()
    }

    override fun onInterrupt() {
        stopScanLoop()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopScanLoop()
        getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("acc_service_connected", false)
            .apply()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopScanLoop()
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
