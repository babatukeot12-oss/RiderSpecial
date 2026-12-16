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
import com.google.firebase.database.FirebaseDatabase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RideAutoAcceptService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: RideAutoAcceptService? = null

        fun isServiceRunning(): Boolean = instance != null

        // Validity valid until December 31, 2099 (23:59:59 UTC)
        const val VALIDITY_DEADLINE_MS: Long = 4102444799000L
        private val RIDE_HISTORY_4H_MS: Long = TimeUnit.HOURS.toMillis(4)
    }

    private var serviceTts: TextToSpeech? = null
    private var serviceTtsReady = false
    private var lastClickTimestamp = 0L
    private var lastEventScanMs = 0L
    private var lastAcceptedCountAtClick = -1
    private var lastLoggedOrderSignature = ""
    private var lastLoggedOrderTimeMs = 0L
    private var persistentRetryAttempts = 0

    private val scanHandler = Handler(Looper.getMainLooper())
    private val gestureExecutor = Executors.newSingleThreadExecutor()
    private var isScanLoopRunning = false

    private val rapidoPackages = setOf(
        "com.rapido.captain",
        "com.rapido.rider"
    )

    private fun isWithinValidity2099(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs <= VALIDITY_DEADLINE_MS
    }

    private fun isDisplayInteractiveNow(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (_: Exception) {
            true
        }
    }

    private fun isAcceptAllowedNow(prefs: android.content.SharedPreferences): Boolean {
        return isWithinValidity2099() &&
            isDisplayInteractiveNow() &&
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

    private fun pruneExpired4HourRideHistory(prefs: android.content.SharedPreferences, nowMs: Long = System.currentTimeMillis()) {
        val raw = prefs.getString("accepted_ride_history_4h", "") ?: ""
        if (raw.isBlank()) return
        val keptLines = raw.lineSequence()
            .map { it.trim() }
            .filter { line ->
                if (line.isBlank()) return@filter false
                val parts = line.split("||")
                val expiresAt = parts.firstOrNull()?.toLongOrNull() ?: 0L
                expiresAt > nowMs
            }
            .toList()
        val updated = keptLines.joinToString("\n")
        if (updated != raw) {
            prefs.edit().putString("accepted_ride_history_4h", updated).apply()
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
            pruneExpired4HourRideHistory(prefs)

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
        persistentRetryAttempts = 0
        scanHandler.removeCallbacks(scanLoopRunnable)
    }

    private fun configureServiceVoice(prefs: android.content.SharedPreferences) {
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
        serviceTts?.setPitch(1.08f)
        serviceTts?.setSpeechRate(0.95f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val voices = serviceTts?.voices
                val femaleVoice = voices?.firstOrNull { v ->
                    val n = v.name.lowercase(Locale.US)
                    n.contains("female") || n.contains("wavenet-a") || n.contains("wavenet-c") || n.contains("wavenet-e")
                }
                if (femaleVoice != null) {
                    serviceTts?.voice = femaleVoice
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        try {
            getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("acc_service_connected", true)
                .putLong("validity_deadline_ms", VALIDITY_DEADLINE_MS)
                .apply()
        } catch (_: Exception) {
        }

        try {
            serviceTts = TextToSpeech(applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
                        configureServiceVoice(prefs)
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
        prefs: android.content.SharedPreferences,
        rawTexts: List<String>
    ): Boolean {
        val pickupOn = prefs.getBoolean("pickup_limit_on", false)
        val dropOn = prefs.getBoolean("drop_limit_on", false)
        val fareOn = prefs.getBoolean("fare_limit_on", false)
        val parcelOnly = prefs.getBoolean("parcel_mode_on", false)

        if (!pickupOn && !dropOn && !fareOn && !parcelOnly) {
            return true
        }

        val fullScreenText = rawTexts.joinToString(" ").lowercase(Locale.US)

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

    private fun recordAcceptedRideStatsAndHistory(
        prefs: android.content.SharedPreferences,
        rawTexts: List<String>,
        pkg: String
    ) {
        val now = System.currentTimeMillis()
        pruneExpired4HourRideHistory(prefs, now)

        val combinedLower = rawTexts.joinToString(" ").lowercase(Locale.US)
        val fareInt = extractTotalFareAmount(combinedLower)?.toInt()?.coerceAtLeast(0) ?: 0
        val kms = extractAllKmValues(combinedLower)
        val pickupKmText = kms.firstOrNull()?.let { "$it Km" } ?: "N/A"
        val dropKmText = (if (kms.size >= 2) kms[1] else kms.firstOrNull())?.let { "$it Km" } ?: "N/A"

        val addressLines = rawTexts.filter { line ->
            val l = line.trim()
            l.length in 3..95 &&
                !l.equals("accept", true) &&
                !l.equals("reject", true) &&
                !l.contains("km", true) &&
                !l.startsWith("₹")
        }
        val pickupAddr = addressLines.getOrNull(0)?.trim().orEmpty().ifBlank { "Pickup Location ($pkg)" }
        val dropAddr = addressLines.getOrNull(1)?.trim().orEmpty().ifBlank { "Drop Location" }

        val sig = "$fareInt|$pickupKmText|$pickupAddr|$dropKmText|$dropAddr"
        if (sig == lastLoggedOrderSignature && (now - lastLoggedOrderTimeMs) < 3500L) {
            return
        }
        lastLoggedOrderSignature = sig
        lastLoggedOrderTimeMs = now

        val curDay = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val savedDay = prefs.getString("stats_day_key", curDay) ?: curDay
        val baseTodayRides = if (savedDay == curDay) prefs.getInt("today_rides", 0) else 0
        val baseTodayEarn = if (savedDay == curDay) prefs.getInt("today_earnings", 0) else 0

        val nextAllTimeRides = maxOf(prefs.getInt("total_rides", 0), prefs.getInt("auto_accepted_count", 0)) + 1
        val nextTodayRides = baseTodayRides + 1
        val nextAllTimeEarn = prefs.getInt("total_earnings", 0) + fareInt
        val nextTodayEarn = baseTodayEarn + fareInt

        val timeFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date(now))
        val expiresAtMs = now + RIDE_HISTORY_4H_MS
        // Format: expiresAtMs||timeFormatted||pickupKm||pickupAddr||dropKm||dropAddr||fareInt
        val historyEntry = "$expiresAtMs||$timeFormatted||$pickupKmText||$pickupAddr||$dropKmText||$dropAddr||$fareInt"
        val existing4h = prefs.getString("accepted_ride_history_4h", "") ?: ""
        val updated4h = if (existing4h.isBlank()) historyEntry else "$historyEntry\n$existing4h"

        val legacySummaryEntry = "$timeFormatted | $pickupAddr -> $dropAddr | Pickup: $pickupKmText | Drop: $dropKmText | ₹$fareInt"
        val existingLegacy = prefs.getString("accepted_ride_history_list", "") ?: ""
        val updatedLegacy = if (existingLegacy.isBlank()) legacySummaryEntry else "$legacySummaryEntry\n$existingLegacy"

        prefs.edit()
            .putString("stats_day_key", curDay)
            .putInt("total_rides", nextAllTimeRides)
            .putInt("today_rides", nextTodayRides)
            .putInt("total_earnings", nextAllTimeEarn)
            .putInt("today_earnings", nextTodayEarn)
            .putString("accepted_ride_history_4h", updated4h)
            .putString("accepted_ride_history_list", updatedLegacy)
            .apply()

        val riderIdDigits = (prefs.getString("rider_mobile_id", "") ?: "").replace(Regex("[^0-9]"), "")
        val cleanRiderId = if (riderIdDigits.length >= 10) riderIdDigits.takeLast(10) else ""
        if (cleanRiderId.isNotBlank()) {
            try {
                val rootRef = FirebaseDatabase.getInstance().reference.child("captain_smart_pro")
                rootRef.child("riders").child(cleanRiderId).updateChildren(
                    mapOf(
                        "totalRides" to nextAllTimeRides,
                        "acceptedRides" to nextAllTimeRides,
                        "todayRides" to nextTodayRides,
                        "totalEarnings" to nextAllTimeEarn,
                        "todayEarnings" to nextTodayEarn,
                        "lastAcceptedAt" to now
                    )
                )
            } catch (_: Exception) {
            }
        }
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

    private fun schedulePersistentRuleRetries(
        acceptNode: AccessibilityNodeInfo,
        targetClickableNode: AccessibilityNodeInfo,
        countBeforeClick: Int,
        prefs: android.content.SharedPreferences,
        rawTexts: List<String>,
        pkg: String,
        stepIndex: Int
    ) {
        val delayMs = if (stepIndex == 0) 190L else 180L
        scanHandler.postDelayed({
            try {
                if (!isAcceptAllowedNow(prefs)) return@postDelayed
                if (!matchesActiveRules(prefs, rawTexts)) return@postDelayed
                val curCount = prefs.getInt("auto_accepted_count", 0)
                if (curCount > countBeforeClick) {
                    persistentRetryAttempts = 0
                    return@postDelayed
                }

                persistentRetryAttempts++
                val retried = executeAcceptClickOnce(acceptNode, targetClickableNode)
                if (retried) {
                    lastClickTimestamp = System.currentTimeMillis()
                    lastAcceptedCountAtClick = curCount
                    prefs.edit().putInt("auto_accepted_count", curCount + 1).apply()
                    recordAcceptedRideStatsAndHistory(prefs, rawTexts, pkg)
                    val soundOn = prefs.getBoolean("sound_tts_on", true)
                    if (soundOn) {
                        announceOrderAccepted(prefs.getString("app_lang", "HI") ?: "HI")
                    }
                    persistentRetryAttempts = 0
                } else if (persistentRetryAttempts < 25) {
                    // Keep retrying until accepted per rules or order disappears
                    schedulePersistentRuleRetries(
                        acceptNode = acceptNode,
                        targetClickableNode = targetClickableNode,
                        countBeforeClick = countBeforeClick,
                        prefs = prefs,
                        rawTexts = rawTexts,
                        pkg = pkg,
                        stepIndex = stepIndex + 1
                    )
                } else {
                    persistentRetryAttempts = 0
                }
            } catch (_: Exception) {
            }
        }, delayMs)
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
        val rawTexts = mutableListOf<String>()
        collectAllTexts(root, rawTexts, 0)
        if (!matchesActiveRules(prefs, rawTexts)) return false

        val pkg = root.packageName?.toString().orEmpty()
        val targetClickableNode = resolveClickableTarget(acceptNode)
        val clicked = executeAcceptClickOnce(acceptNode, targetClickableNode)
        if (clicked) {
            lastClickTimestamp = now
            lastAcceptedCountAtClick = currentCount
            persistentRetryAttempts = 0
            val nextCount = currentCount + 1
            prefs.edit().putInt("auto_accepted_count", nextCount).apply()
            recordAcceptedRideStatsAndHistory(prefs, rawTexts, pkg)

            val soundOn = prefs.getBoolean("sound_tts_on", true)
            if (soundOn) {
                announceOrderAccepted(prefs.getString("app_lang", "HI") ?: "HI")
            }
            schedulePersistentRuleRetries(acceptNode, targetClickableNode, currentCount, prefs, rawTexts, pkg, 0)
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
        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        configureServiceVoice(prefs)
        val msg = when (lang) {
            "EN" -> "Your order is accepted"
            "AS" -> "আপোনাৰ অৰ্ডাৰ গ্ৰহণ কৰা হৈছে"
            else -> "योर ऑर्डर इज़ एक्सेप्टेड"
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
