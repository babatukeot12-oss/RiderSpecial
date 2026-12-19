package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.firebase.database.FirebaseDatabase

class CaptainSmartAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastActionTime = 0L
    private val cooldownMs = 600L

    private val targetPackages = setOf(
        "com.rapido.rider",
        "com.rapido.passenger",
        "com.olacabs.oladriver",
        "com.ubercab.driver",
        "com.riderspecial.app"
    )

    private val acceptKeywords = listOf(
        "accept",
        "accept order",
        "accept ride",
        "swipe to accept",
        "take ride",
        "confirm",
        "स्वीकार",
        "एक्सेप्ट"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityEvent.FEEDBACK_GENERIC
            notificationTimeout = 50L
            flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityEvent.CONTENTS_CHANGE_TYPE_SUBTREE or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in targetPackages) return

        val prefs = getSharedPreferences("csp_prefs", Context.MODE_PRIVATE)
        val autoAcceptEnabled = prefs.getBoolean("auto_accept_enabled", true)
        if (!autoAcceptEnabled) return

        val now = System.currentTimeMillis()
        if (now - lastActionTime < cooldownMs) return

        val root = rootInActiveWindow ?: return
        val fullText = StringBuilder()
        collectAllText(root, fullText)
        val screenText = fullText.toString().lowercase()

        val parcelOnly = prefs.getBoolean("parcel_only", false)
        if (parcelOnly && !screenText.contains("parcel") && !screenText.contains("delivery")) {
            return
        }

        val onlyRapido = prefs.getBoolean("only_rapido", true)
        if (onlyRapido && !pkg.contains("rapido") && pkg != packageName) {
            return
        }

        val clicked = findAndClickAccept(root)
        if (clicked) {
            lastActionTime = now
            val fare = extractFirstNumber(screenText, Regex("""₹\s*(\d+)""")) ?: prefs.getInt("max_fare", 50)
            recordAcceptedRide(pkg, fare, parcelOnly)
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun collectAllText(node: AccessibilityNodeInfo?, out: StringBuilder) {
        if (node == null) return
        node.text?.let {
            if (it.isNotBlank()) out.append(it).append(' ')
        }
        node.contentDescription?.let {
            if (it.isNotBlank()) out.append(it).append(' ')
        }
        for (i in 0 until node.childCount) {
            collectAllText(node.getChild(i), out)
        }
    }

    private fun findAndClickAccept(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false

        val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").lowercase().trim()
        val matchesKeyword = acceptKeywords.any { label.contains(it) }

        if (matchesKeyword) {
            if (node.isClickable) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            var parent = node.parent
            while (parent != null) {
                if (parent.isClickable) {
                    return parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                parent = parent.parent
            }
        }

        for (i in 0 until node.childCount) {
            if (findAndClickAccept(node.getChild(i))) return true
        }
        return false
    }

    private fun extractFirstNumber(text: String, regex: Regex): Int? {
        return regex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun recordAcceptedRide(pkg: String, fare: Int, isParcel: Boolean) {
        val now = System.currentTimeMillis()
        val platform = when {
            pkg.contains("rapido") -> "Rapido"
            pkg.contains("ola") -> "Ola"
            pkg.contains("uber") -> "Uber"
            else -> "Rapido"
        }
        val rec = mapOf(
            "id" to "ride_$now",
            "platform" to platform,
            "pickupPlace" to "Auto-Captured",
            "dropPlace" to "Auto-Captured",
            "pickupKm" to 1.0,
            "dropKm" to 4.0,
            "fare" to fare,
            "parcelMode" to isParcel,
            "status" to "AUTO_ACCEPTED",
            "timestamp" to now
        )
        runCatching {
            FirebaseDatabase.getInstance().reference
                .child("captain_smart_pro/rides_12h/ride_$now")
                .setValue(rec)
        }
        sendBroadcast(Intent("com.riderspecial.app.RIDE_AUTO_ACCEPTED").apply {
            putExtra("platform", platform)
            putExtra("fare", fare)
        })
    }
}
