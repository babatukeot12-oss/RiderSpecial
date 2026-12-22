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

class RideAutoAcceptService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var retryRunnable: Runnable? = null
    private var retryCount = 0
    private var lastHandledSignature = ""
    private var lastHandledAtMs = 0L

    private val acceptKeywords = listOf(
        "accept", "accept ride", "accept order",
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
        collectTexts(root, texts)
        val joinedText = texts.joinToString(" | ")

        val parsed = parseRideTelemetry(joinedText)
        val parcelMode = prefs.getBoolean("parcel_on", false)
        val isParcelRide = joinedText.lowercase(Locale.ROOT).contains("parcel") ||
            joinedText.lowercase(Locale.ROOT).contains("package") ||
            joinedText.contains("पार्सल")

        if (parcelMode && !isParcelRide && joinedText.lowercase(Locale.ROOT).contains("passenger")) {
            return
        }

        val pickupFilterOn = prefs.getBoolean("pickup_filter_on", false)
        val maxPickupKm = prefs.getString("pickup_km", "50")?.toDoubleOrNull() ?: 50.0
        val dropFilterOn = prefs.getBoolean("drop_filter_on", false)
        val maxDropKm = prefs.getString("drop_km", "100")?.toDoubleOrNull() ?: 100.0
        val minFareFilterOn = prefs.getBoolean("min_fare_filter_on", false)
        val minFare = prefs.getString("min_fare", "50")?.toIntOrNull() ?: 50

        if (pickupFilterOn && parsed.pickupKm > 0.0 && maxPickupKm > 0.0 && parsed.pickupKm > maxPickupKm) return
        if (dropFilterOn && parsed.dropKm > 0.0 && maxDropKm > 0.0 && parsed.dropKm > maxDropKm) return
        if (minFareFilterOn && parsed.totalFare > 0 && parsed.totalFare < minFare) return

        val targetNode = findAcceptNode(root) ?: return
        val signature = "${parsed.pickupKm}_${parsed.dropKm}_${parsed.totalFare}_${targetNode.text}"
        val now = System.currentTimeMillis()

        if (signature != lastHandledSignature || (now - lastHandledAtMs) > 4000L) {
            lastHandledSignature = signature
            lastHandledAtMs = now
            retryCount = 0
        }

        cancelPendingRetries()
        // 0.00ms immediate attempt
        if (tryClickNodeOrGesture(targetNode)) {
            sendVerifiedAccepted(parsed, parcelMode, retryCount + 1)
            return
        }

        // Continuous fast retry loop (1ms, 2ms, 3ms... up to 60 attempts)
        scheduleRetryLoop(parsed, parcelMode)
    }

    private fun scheduleRetryLoop(parsed: RideTelemetry, parcelMode: Boolean) {
        retryRunnable = object : Runnable {
            override fun run() {
                val prefs = getSharedPreferences("csp_prefs", Context.MODE_PRIVATE)
                if (!prefs.getBoolean("auto_accept_on", false)) return

                val root = rootInActiveWindow
                val node = if (root != null) findAcceptNode(root) else null
                retryCount += 1

                if (node != null && tryClickNodeOrGesture(node)) {
                    sendVerifiedAccepted(parsed, parcelMode, retryCount)
                    return
                }

                if (retryCount < 60) {
                    val delayMs = retryCount.coerceIn(1, 25).toLong()
                    mainHandler.postDelayed(this, delayMs)
                }
            }
        }
        mainHandler.postDelayed(retryRunnable!!, 1L)
    }

    private fun cancelPendingRetries() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
    }

    private fun tryClickNodeOrGesture(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 4) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            parent = parent.parent
            depth++
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 0 && rect.height() > 0) {
                val cx = rect.exactCenterX()
                val cy = rect.exactCenterY()
                val path = Path().apply { moveTo(cx, cy) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, 16L))
                    .build()
                return dispatchGesture(gesture, null, null)
            }
        }
        return false
    }

    private fun findAcceptNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val label = (current.text?.toString() ?: current.contentDescription?.toString() ?: "")
                .trim()
                .lowercase(Locale.ROOT)
            if (label.isNotEmpty() && acceptKeywords.any { kw -> label == kw || label.contains(kw) }) {
                return current
            }
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun collectTexts(node: AccessibilityNodeInfo, out: MutableList<String>) {
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectTexts(it, out) }
        }
    }

    private data class RideTelemetry(
        val pickupKm: Double = 0.0,
        val dropKm: Double = 0.0,
        val totalFare: Int = 0
    )

    private fun parseRideTelemetry(text: String): RideTelemetry {
        val kmMatches = Regex("""(\d+(?:\.\d+)?)\s*(?:km|KM|किमी|கி\.மீ|కి\.మీ|ಕಿ\.ಮೀ)""")
            .findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }
            .toList()
        val pickupKm = kmMatches.getOrNull(0) ?: 0.0
        val dropKm = kmMatches.getOrNull(1) ?: 0.0

        val fareMatches = Regex("""(?:₹|Rs\.?|INR)\s*(\d+)""")
            .findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .toList()
        val totalFare = fareMatches.maxOrNull() ?: 0

        return RideTelemetry(pickupKm = pickupKm, dropKm = dropKm, totalFare = totalFare)
    }

    private fun sendVerifiedAccepted(parsed: RideTelemetry, parcelMode: Boolean, attempts: Int) {
        val intent = Intent("com.riderspecial.app.ACTION_RIDE_ACCEPTED").apply {
            setPackage(packageName)
            putExtra("verified_original", true)
            putExtra("platform", "Rapido")
            putExtra("ride_id", "rapido_${System.currentTimeMillis()}")
            putExtra("pickup_km", parsed.pickupKm)
            putExtra("drop_km", parsed.dropKm)
            putExtra("fare", parsed.totalFare)
            putExtra("tip", 0)
            putExtra("parcel_mode", parcelMode)
            putExtra("retry_attempts", attempts)
        }
        sendBroadcast(intent)
        cancelPendingRetries()
    }

    override fun onInterrupt() {
        cancelPendingRetries()
    }

    override fun onDestroy() {
        cancelPendingRetries()
        super.onDestroy()
    }
}
