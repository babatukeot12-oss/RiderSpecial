package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class RideAutoAcceptService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastTapTime = 0L
    private var lastLoggedSignature = ""
    private var lastLoggedTime = 0L

    private data class CandidateOrder(
        val rawText: String,
        val amount: Double?,
        val pickupKm: Double?,
        val dropKm: Double?,
        val isParcel: Boolean,
        val acceptRect: Rect?
    )

    private val fastRetryRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val engineActive = prefs.getBoolean("engine_active", true)
            val autoAcceptEnabled = prefs.getBoolean("auto_accept_enabled", true)
            val retryMs = prefs.getLong("repeat_tap_interval_ms", 185L).coerceIn(180L, 260L)

            if (engineActive && autoAcceptEnabled) {
                evaluateAndTapOrders(prefs)
                handler.postDelayed(this, retryMs)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains("repeat_tap_interval_ms")) {
            prefs.edit().putLong("repeat_tap_interval_ms", 185L).apply()
        }
        if (!prefs.contains("engine_active")) {
            prefs.edit().putBoolean("engine_active", true).apply()
        }
        if (!prefs.contains("auto_accept_enabled")) {
            prefs.edit().putBoolean("auto_accept_enabled", true).apply()
        }
        cleanupExpiredHistory(prefs)
        handler.removeCallbacks(fastRetryRunnable)
        handler.post(fastRetryRunnable)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cleanupExpiredHistory(prefs)
        if (!prefs.getBoolean("engine_active", true)) return
        if (!prefs.getBoolean("auto_accept_enabled", true)) return
        evaluateAndTapOrders(prefs)
    }

    override fun onInterrupt() {
        handler.removeCallbacks(fastRetryRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(fastRetryRunnable)
    }

    private fun evaluateAndTapOrders(prefs: android.content.SharedPreferences) {
        val root = rootInActiveWindow ?: return
        val ownPkg = packageName

        val onlyRapido = prefs.getBoolean("filter_only_rapido", false)
        val minFareEnabled = prefs.getBoolean("filter_min_fare_enabled", false)
        val minFareValue = prefs.getString("min_fare_value", "0")?.toDoubleOrNull() ?: 0.0

        val parcelModeOn = prefs.getBoolean("parcel_mode_enabled", false)
        val parcelMinFare = prefs.getString("parcel_min_fare_value", minFareValue.toString())
            ?.toDoubleOrNull() ?: minFareValue

        val pickupEnabled = prefs.getBoolean("filter_pickup_enabled", false)
        val maxPickupKm = prefs.getString("max_pickup_km", "999")?.toDoubleOrNull() ?: 999.0

        val dropEnabled = prefs.getBoolean("filter_drop_enabled", false)
        val maxDropKm = prefs.getString("max_drop_km", "999")?.toDoubleOrNull() ?: 999.0

        val retryMs = prefs.getLong("repeat_tap_interval_ms", 185L).coerceIn(180L, 260L)
        val now = System.currentTimeMillis()
        if (now - lastTapTime < retryMs) return

        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, allNodes)

        val acceptButtons = mutableListOf<AccessibilityNodeInfo>()
        val textBlocks = mutableListOf<Pair<String, Rect>>()

        for (node in allNodes) {
            val pkg = node.packageName?.toString() ?: ""
            if (pkg == ownPkg) continue
            if (onlyRapido && pkg.isNotEmpty() && !pkg.lowercase(Locale.ROOT).contains("rapido")) {
                continue
            }

            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.isEmpty) continue

            val label = buildNodeLabel(node)
            if (label.isNotEmpty()) {
                textBlocks.add(label to rect)
            }

            if (isAcceptButton(node, label)) {
                acceptButtons.add(node)
            }
        }

        if (acceptButtons.isEmpty()) return

        val candidates = mutableListOf<CandidateOrder>()
        for (btn in acceptButtons) {
            val btnRect = Rect()
            btn.getBoundsInScreen(btnRect)
            if (btnRect.isEmpty) continue

            val nearbyTexts = collectNearbyTexts(textBlocks, btnRect)
            val combinedText = nearbyTexts.joinToString(" | ").trim()
            val amount = extractAmount(combinedText)
            val pickupKm = extractPickupDistance(combinedText)
            val dropKm = extractDropDistance(combinedText)
            val isParcel = combinedText.lowercase(Locale.ROOT).contains("parcel")

            val passesParcel = !parcelModeOn || !isParcel || ((amount ?: 0.0) >= parcelMinFare)
            val passesFare = !minFareEnabled || (amount != null && amount >= minFareValue)
            val passesPickup = !pickupEnabled || (pickupKm != null && pickupKm <= maxPickupKm)
            val passesDrop = !dropEnabled || (dropKm != null && dropKm <= maxDropKm)

            if (passesParcel && passesFare && passesPickup && passesDrop) {
                candidates.add(
                    CandidateOrder(
                        rawText = combinedText,
                        amount = amount,
                        pickupKm = pickupKm,
                        dropKm = dropKm,
                        isParcel = isParcel,
                        acceptRect = btnRect
                    )
                )
            }
        }

        val bestOrder = candidates.maxByOrNull { it.amount ?: -1.0 } ?: return
        val targetRect = bestOrder.acceptRect ?: return

        val tapX = targetRect.exactCenterX()
        val tapY = targetRect.exactCenterY()
        dispatchQuickTap(tapX, tapY)
        lastTapTime = now

        recordAcceptedOrder(prefs, bestOrder, now)
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        out.add(node)
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out)
        }
    }

    private fun buildNodeLabel(node: AccessibilityNodeInfo): String {
        val parts = mutableListOf<String>()
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        return parts.joinToString(" ").trim()
    }

    private fun isAcceptButton(node: AccessibilityNodeInfo, label: String): Boolean {
        val lower = label.lowercase(Locale.ROOT)
        val hasAcceptWord = lower.contains("accept") ||
            lower.contains("confirm") ||
            lower.contains("take order") ||
            label.contains("स्वीकार") ||
            label.contains("एक्सेप्ट")
        val clickableOrDescendant = node.isClickable || (node.parent?.isClickable == true)
        return hasAcceptWord && clickableOrDescendant
    }

    private fun collectNearbyTexts(
        textBlocks: List<Pair<String, Rect>>,
        btnRect: Rect
    ): List<String> {
        val verticalWindow = max(460, btnRect.height() * 7)
        val topLimit = btnRect.top - verticalWindow
        val bottomLimit = btnRect.bottom + verticalWindow

        return textBlocks
            .filter { (_, r) -> r.bottom >= topLimit && r.top <= bottomLimit }
            .sortedWith(compareBy({ it.second.top }, { it.second.left }))
            .map { it.first }
            .distinct()
    }

    private fun extractAmount(text: String): Double? {
        val rupeeRegex = Regex("""(?:₹|rs\.?|inr)\s*([0-9]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val rupeeMatch = rupeeRegex.find(text)
        if (rupeeMatch != null) {
            return rupeeMatch.groupValues[1].toDoubleOrNull()
        }
        val numRegex = Regex("""\b([2-9][0-9]{1,3}|[1-9][0-9]{2,3})(?:\.[0-9]{1,2})?\b""")
        return numRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun extractPickupDistance(text: String): Double? {
        val pickupRegex = Regex(
            """(?:pickup|pick\s*up|पिकअप)[^0-9]{0,20}([0-9]+(?:\.[0-9]+)?)\s*km""",
            RegexOption.IGNORE_CASE
        )
        return pickupRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun extractDropDistance(text: String): Double? {
        val dropRegex = Regex(
            """(?:drop|dropoff|drop\s*off|ड्रॉप)[^0-9]{0,20}([0-9]+(?:\.[0-9]+)?)\s*km""",
            RegexOption.IGNORE_CASE
        )
        return dropRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun dispatchQuickTap(x: Float, y: Float) {
        val safeX = max(10f, x)
        val safeY = max(10f, y)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun recordAcceptedOrder(
        prefs: android.content.SharedPreferences,
        order: CandidateOrder,
        timestampMs: Long
    ) {
        val sig = "${order.amount ?: ""}|${order.rawText.take(90)}"
        if (sig == lastLoggedSignature && (timestampMs - lastLoggedTime) < 2500L) {
            return
        }
        lastLoggedSignature = sig
        lastLoggedTime = timestampMs

        cleanupExpiredHistory(prefs, timestampMs)

        val historyJson = prefs.getString("rider_history_4h", "[]") ?: "[]"
        val arr = try {
            JSONArray(historyJson)
        } catch (_: Exception) {
            JSONArray()
        }

        val item = JSONObject().apply {
            put("timestamp", timestampMs)
            put("amount", order.amount ?: 0.0)
            put("pickupKm", order.pickupKm ?: 0.0)
            put("dropKm", order.dropKm ?: 0.0)
            put("rawText", order.rawText)
        }

        val updatedArr = JSONArray().apply {
            put(item)
            val limit = min(arr.length(), 99)
            for (i in 0 until limit) {
                put(arr.get(i))
            }
        }

        val earnedAmount = order.amount ?: 0.0
        val currentTotalRides = prefs.getInt("all_time_rides", 0) + 1
        val currentTotalEarning = prefs.getDoubleCompat("all_time_earning", 0.0) + earnedAmount
        val currentTodayRides = prefs.getInt("today_rides", 0) + 1
        val currentTodayEarning = prefs.getDoubleCompat("today_earning", 0.0) + earnedAmount

        prefs.edit()
            .putString("rider_history_4h", updatedArr.toString())
            .putInt("all_time_rides", currentTotalRides)
            .putString("all_time_earning_str", String.format(Locale.US, "%.2f", currentTotalEarning))
            .putInt("today_rides", currentTodayRides)
            .putString("today_earning_str", String.format(Locale.US, "%.2f", currentTodayEarning))
            .apply()

        sendBroadcast(Intent(ACTION_HISTORY_UPDATED).apply {
            setPackage(packageName)
        })
    }

    private fun cleanupExpiredHistory(
        prefs: android.content.SharedPreferences,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val fourHoursMs = 4L * 60L * 60L * 1000L
        val raw = prefs.getString("rider_history_4h", "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }

        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val ts = obj.optLong("timestamp", 0L)
            if (nowMs - ts <= fourHoursMs) {
                kept.put(obj)
            }
        }

        if (kept.length() != arr.length()) {
            prefs.edit().putString("rider_history_4h", kept.toString()).apply()
        }
    }

    private fun android.content.SharedPreferences.getDoubleCompat(key: String, defaultVal: Double): Double {
        return getString("${key}_str", null)?.toDoubleOrNull() ?: defaultVal
    }

    companion object {
        const val PREFS_NAME = "captain_smart_pro_prefs"
        const val ACTION_HISTORY_UPDATED = "com.riderspecial.app.ACTION_HISTORY_UPDATED"
    }
}
