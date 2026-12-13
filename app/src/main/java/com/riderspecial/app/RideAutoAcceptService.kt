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
    private var lastAcceptedCountAtClick = -1

    private val scanHandler = Handler(Looper.getMainLooper())
    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var isScanLoopRunning = false

    private val rapidoPackages = setOf(
        "com.rapido.captain",
        "com.rapido.rider"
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

    private fun isAllowedPackage(pkg: String, onlyRapido: Boolean): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false
        if (!onlyRapido) return true
        return rapidoPackages.contains(pkg) || pkg.contains("rapido", ignoreCase = true)
    }

    private fun collectRoots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        try {
            rootInActiveWindow?.let { list.add(it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                windows?.forEach { w ->
                    w?.root?.let { r ->
                        if (list.none { it == r }) {
                            list.add(r)
                        } else {
                            try { r.recycle() } catch (_: Exception) {}
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun recycleRoots(roots: List<AccessibilityNodeInfo>) {
        for (r in roots) {
            try {
                r.recycle()
            } catch (_: Exception) {
            }
        }
    }

    private val scanLoopRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
            if (!isAcceptAllowedNow(prefs)) {
                stopScanLoop()
                return
            }
            isScanLoopRunning = true

            val speedMs = prefs.getLong("repeat_tap_interval_ms", 180L).coerceIn(150L, 2500L)
            val onlyRapido = prefs.getBoolean("only_ola_rapido_on", false)

            val roots = collectRoots()
            try {
                for (root in roots) {
                    val pkg = root.packageName?.toString().orEmpty()
                    if (isAllowedPackage(pkg, onlyRapido)) {
                        if (tryAcceptRideOnScreen(root, prefs)) break
                    }
                }
            } finally {
                recycleRoots(roots)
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
        try {
            getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("acc_service_connected", true)
                .apply()
        } catch (_: Exception) {
        }

        try {
            serviceTts = TextToSpeech(applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                        val lang = prefs.getString("app_lang", "EN") ?: "EN"
                        val loc = when (lang) {
                            "HI" -> Locale("hi", "IN")
                            "AS" -> Locale("as", "IN")
                            else -> Locale.US
                        }
                        val res = serviceTts?.setLanguage(loc)
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            serviceTts?.language = Locale.US
                        }
                        serviceTts?.setSpeechRate(0.95f)
                        serviceTtsReady = true
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        startScanLoopIfNeeded()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        if (!isAcceptAllowedNow(prefs)) {
            stopScanLoop()
            return
        }

        startScanLoopIfNeeded()

        val onlyRapido = prefs.getBoolean("only_ola_rapido_on", false)
        if (!isAllowedPackage(pkg, onlyRapido)) return

        val now = System.currentTimeMillis()
        if (now - lastEventScanMs < 90L) return
        lastEventScanMs = now

        val roots = collectRoots()
        try {
            for (root in roots) {
                val rPkg = root.packageName?.toString().orEmpty()
                if (isAllowedPackage(rPkg, onlyRapido)) {
                    if (tryAcceptRideOnScreen(root, prefs)) break
                }
            }
        } finally {
            recycleRoots(roots)
        }
    }

    private fun matchesActiveRules(
        root: AccessibilityNodeInfo,
        prefs: android.content.SharedPreferences
    ): Boolean {
        val pickupOn = prefs.getBoolean("pickup_limit_on", false)
        val dropOn = prefs.getBoolean("drop_limit_on", false)
        val fareOn = prefs.getBoolean("fare_limit_on", false)
        val parcelOnly = prefs.getBoolean("parcel_mode_on", false)

        if (!pickupOn && !dropOn && !fareOn && !parcelOnly) {
            return true
        }

        val allTexts = mutableListOf<String>()
        collectAllTexts(root, allTexts, 0)
        val fullScreenText = allTexts.joinToString(" ").lowercase(Locale.US)

        if (parcelOnly) {
            val hasParcelKeyword = fullScreenText.contains("parcel") ||
                fullScreenText.contains("parcel order") ||
                fullScreenText.contains("delivery") ||
                fullScreenText.contains("courier")
            if (!hasParcelKeyword) return false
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
                val pickupKm = distances.firstOrNull()
                if (pickupKm == null || pickupKm > maxPickup) {
                    return false
                }
            }
        }

        if (dropOn) {
            val maxDrop = prefs.getString("drop_km", "")?.trim()?.toDoubleOrNull()
            if (maxDrop != null && maxDrop > 0.0) {
                val dropKm = if (distances.size >= 2) distances[1] else distances.firstOrNull()
                if (dropKm == null || dropKm > maxDrop) {
                    return false
                }
            }
        }

        return true
    }

    private fun executeAcceptClickOnce(
        acceptNode: AccessibilityNodeInfo,
        targetClickableNode: AccessibilityNodeInfo
    ): Boolean {
        val gestureSent = tapNodeCenterGesture(targetClickableNode) || tapNodeCenterGesture(acceptNode)
        val actionClicked = if (!gestureSent) {
            targetClickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                (targetClickableNode !== acceptNode && acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        } else {
            false
        }
        return gestureSent || actionClicked
    }

    private fun schedule190msRetryIfStillPending(
        acceptNode: AccessibilityNodeInfo,
        targetClickableNode: AccessibilityNodeInfo,
        countBeforeClick: Int,
        prefs: android.content.SharedPreferences
    ) {
        scanHandler.postDelayed({
            try {
                if (!isAcceptAllowedNow(prefs)) return@postDelayed
                val curCount = prefs.getInt("auto_accepted_count", 0)
                if (curCount > countBeforeClick) return@postDelayed

                val retried = executeAcceptClickOnce(acceptNode, targetClickableNode)
                if (retried) {
                    lastClickTimestamp = System.currentTimeMillis()
                    lastAcceptedCountAtClick = curCount
                    prefs.edit().putInt("auto_accepted_count", curCount + 1).apply()
                    val soundOn = prefs.getBoolean("sound_tts_on", true)
                    if (soundOn) {
                        announceOrderAccepted(prefs.getString("app_lang", "EN") ?: "EN")
                    }
                }
            } catch (_: Exception) {
            }
        }, 190L)
    }

    private fun tryAcceptRideOnScreen(
        root: AccessibilityNodeInfo?,
        prefs: android.content.SharedPreferences
    ): Boolean {
        if (root == null || !isAcceptAllowedNow(prefs)) return false

        val now = System.currentTimeMillis()
        val currentCount = prefs.getInt("auto_accepted_count", 0)
        val minGapMs = if (currentCount == lastAcceptedCountAtClick) 180L else 550L
        if (now - lastClickTimestamp < minGapMs) return false

        val acceptNode = findAcceptNode(root, 0) ?: return false
        if (!matchesActiveRules(root, prefs)) return false

        val targetClickableNode = resolveClickableTarget(acceptNode)
        val clicked = executeAcceptClickOnce(acceptNode, targetClickableNode)
        if (clicked) {
            lastClickTimestamp = now
            lastAcceptedCountAtClick = currentCount
            val nextCount = currentCount + 1
            prefs.edit().putInt("auto_accepted_count", nextCount).apply()

            val soundOn = prefs.getBoolean("sound_tts_on", true)
            if (soundOn) {
                announceOrderAccepted(prefs.getString("app_lang", "EN") ?: "EN")
            }
            schedule190msRetryIfStillPending(acceptNode, targetClickableNode, currentCount, prefs)
        }
        return clicked
    }

    private fun resolveClickableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        if (node.isClickable) return node
        var current = node.parent
        var steps = 0
        while (current != null && steps < 5) {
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
            "HI" -> "नया ऑर्डर एक्सेप्ट हो गया है"
            "AS" -> "নতুন অৰ্ডাৰ গ্ৰহণ কৰা হৈছে"
            else -> "New order accepted"
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "auto_accept_voice")
        }
        try {
            serviceTts?.speak(msg, TextToSpeech.QUEUE_FLUSH, params, "auto_accept_voice")
        } catch (_: Exception) {
        }
    }

    private fun findAcceptNode(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 14) return null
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

        val count = node.childCount.coerceAtMost(35)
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
        if (rect.width() < 40 || rect.height() < 28) return false
        val cx = rect.exactCenterX()
        val cy = rect.exactCenterY()
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx, cy)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 16L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return try {
            gestureExecutor.execute {
                try {
                    dispatchGesture(gesture, object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {}
                        override fun onCancelled(gestureDescription: GestureDescription?) {}
                    }, scanHandler)
                } catch (_: Exception) {
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun collectAllTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 14 || out.size > 100) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        val count = node.childCount.coerceAtMost(35)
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
        try {
            getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("acc_service_connected", false)
                .apply()
        } catch (_: Exception) {
        }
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
