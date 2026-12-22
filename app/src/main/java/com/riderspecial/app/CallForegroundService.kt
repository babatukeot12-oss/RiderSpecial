package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class CaptainSmartAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var retryTask: Runnable? = null
    private var attemptCount = 0
    private var lastCardSignature = ""
    private var lastCardSeenAt = 0L

    private val acceptLabels = listOf(
        "accept", "accept ride", "accept order", "take ride",
        "स्वीकार", "राइड स्वीकार", "ऑर्डर स्वीकार",
        "গ্রহণ", "গ্ৰহণ", "স্বীকাৰ",
        "ஏற்க", "ஏற்றுக்கொள்", "பயணத்தை ஏற்க",
        "అంగీకరించు", "రైడ్ అంగీకరించు",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ", "ಅಂಗೀಕರಿಸಿ",
        "അംഗീകരിക്കുക", "സ്വീകരിക്കുക",
        "स्वीकारा", "मान्य करा",
        "સ્વીકારો", "મંજૂર કરો",
        "ਸਵੀਕਾਰ ਕਰੋ",
        "গ্রহণ করুন", "গ্ৰহণ কৰক"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val prefs = getSharedPreferences("csp_prefs", Context.MODE_PRIVATE)
        val autoAcceptOn = prefs.getBoolean("auto_accept_on", false)
        val planExpiresAt = prefs.getLong("plan_expires_at", 0L)
        if (!autoAcceptOn || planExpiresAt <= System.currentTimeMillis()) return

        val pkg = (event.packageName?.toString() ?: "").lowercase(Locale.ROOT)
        val onlyRapido = prefs.getBoolean("only_rapido", true)
        if (onlyRapido && pkg.isNotBlank() && !pkg.contains("rapido")) return

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        collectNodeTexts(root, texts)
        val screenText = texts.joinToString(" | ")

        val parcelMode = prefs.getBoolean("parcel_on", false)
        val lowerScreen = screenText.lowercase(Locale.ROOT)
        val isParcel = lowerScreen.contains("parcel") || lowerScreen.contains("package") || screenText.contains("पार्सल")
        if (parcelMode && !isParcel && lowerScreen.contains("passenger")) return

        val metrics = extractRideMetrics(screenText)
        val pickupOn = prefs.getBoolean("pickup_filter_on", false)
        val maxPickupKm = prefs.getString("pickup_km", "50")?.toDoubleOrNull() ?: 50.0
        val dropOn = prefs.getBoolean("drop_filter_on", false)
        val maxDropKm = prefs.getString("drop_km", "100")?.toDoubleOrNull() ?: 100.0
        val minFareOn = prefs.getBoolean("min_fare_filter_on", false)
        val minFare = prefs.getString("min_fare", "50")?.toIntOrNull() ?: 50

        if (pickupOn && metrics.pickupKm > 0.0 && maxPickupKm > 0.0 && metrics.pickupKm > maxPickupKm) return
        if (dropOn && metrics.dropKm > 0.0 && maxDropKm > 0.0 && metrics.dropKm > maxDropKm) return
        if (minFareOn && metrics.totalFare > 0 && metrics.totalFare < minFare) return

        val acceptNode = findTargetAcceptNode(root) ?: return
        val now = System.currentTimeMillis()
        val sig = "${metrics.pickupKm}_${metrics.dropKm}_${metrics.totalFare}_${acceptNode.text}"
        if (sig != lastCardSignature || (now - lastCardSeenAt) > 4000L) {
            lastCardSignature = sig
            lastCardSeenAt = now
            attemptCount = 0
        }

        stopRetries()
        // 0.00ms first shot
        if (performClickOrGesture(acceptNode)) {
            emitAcceptedBroadcast(metrics, parcelMode, attemptCount + 1)
            return
        }

        // Continuous fast retry loop
        startRetryLoop(metrics, parcelMode)
    }

    private fun startRetryLoop(metrics: RideMetrics, parcelMode: Boolean) {
        retryTask = object : Runnable {
            override fun run() {
                val prefs = getSharedPreferences("csp_prefs", Context.MODE_PRIVATE)
                if (!prefs.getBoolean("auto_accept_on", false)) return

                val root = rootInActiveWindow
                val node = if (root != null) findTargetAcceptNode(root) else null
                attemptCount += 1

                if (node != null && performClickOrGesture(node)) {
                    emitAcceptedBroadcast(metrics, parcelMode, attemptCount)
                    return
                }

                if (attemptCount < 60) {
                    val stepMs = attemptCount.coerceIn(1, 25).toLong()
                    handler.postDelayed(this, stepMs)
                }
            }
        }
        handler.postDelayed(retryTask!!, 1L)
    }

    private fun stopRetries() {
        retryTask?.let { handler.removeCallbacks(it) }
        retryTask = null
    }

    private fun performClickOrGesture(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        var parent = node.parent
        var hops = 0
        while (parent != null && hops < 4) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            parent = parent.parent
            hops++
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) {
                val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, 16L))
                    .build()
                return dispatchGesture(gesture, null, null)
            }
        }
        return false
    }

    private fun findTargetAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "")
                .trim()
                .lowercase(Locale.ROOT)
            if (label.isNotEmpty() && acceptLabels.any { kw -> label == kw || label.contains(kw) }) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun collectNodeTexts(node: AccessibilityNodeInfo, out: MutableList<String>) {
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectNodeTexts(it, out) }
        }
    }

    private data class RideMetrics(
        val pickupKm: Double = 0.0,
        val dropKm: Double = 0.0,
        val totalFare: Int = 0
    )

    private fun extractRideMetrics(text: String): RideMetrics {
        val kms = Regex("""(\d+(?:\.\d+)?)\s*(?:km|KM|किमी|கி\.மீ|కి\.మీ|ಕಿ\.ಮೀ)""")
            .findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .toList()
        val fares = Regex("""(?:₹|Rs\.?|INR)\s*(\d+)""")
            .findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .toList()
        return RideMetrics(
            pickupKm = kms.getOrNull(0) ?: 0.0,
            dropKm = kms.getOrNull(1) ?: 0.0,
            totalFare = fares.maxOrNull() ?: 0
        )
    }

    private fun emitAcceptedBroadcast(metrics: RideMetrics, parcelMode: Boolean, attempts: Int) {
        val prefs = getSharedPreferences("csp_prefs", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastEmit = prefs.getLong("shared_last_accept_ms", 0L)
        if (now - lastEmit < 1200L) {
            stopRetries()
            return
        }
        prefs.edit().putLong("shared_last_accept_ms", now).apply()

        val intent = Intent("com.riderspecial.app.ACTION_RIDE_ACCEPTED").apply {
            setPackage(packageName)
            putExtra("verified_original", true)
            putExtra("platform", "Rapido")
            putExtra("ride_id", "cap_acc_$now")
            putExtra("pickup_km", metrics.pickupKm)
            putExtra("drop_km", metrics.dropKm)
            putExtra("fare", metrics.totalFare)
            putExtra("tip", 0)
            putExtra("parcel_mode", parcelMode)
            putExtra("retry_attempts", attempts)
        }
        sendBroadcast(intent)
        stopRetries()
    }

    override fun onInterrupt() {
        stopRetries()
    }

    override fun onDestroy() {
        stopRetries()
        super.onDestroy()
    }
}
