package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class AutoAcceptService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoAcceptService? = null

        fun isServiceRunning(): Boolean = instance != null
    }

    private var serviceTts: TextToSpeech? = null
    private var serviceTtsReady = false
    private var lastClickTimestamp = 0L

    private val targetPackages = setOf(
        "com.rapido.rider",
        "com.olacabs.oladriver",
        "com.ubercab.driver",
        "com.zomato.delivery",
        "in.swiggy.deliveryapp"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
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
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val prefs = getSharedPreferences("captain_smart_pro_state", Context.MODE_PRIVATE)
        val engineOn = prefs.getBoolean("engine_activated_live", false)
        val autoAcceptOn = prefs.getBoolean("auto_accept_live", false)
        if (!engineOn || !autoAcceptOn) return

        val onlyOlaRapido = prefs.getBoolean("only_ola_rapido_on", true)
        if (onlyOlaRapido && !targetPackages.contains(pkg)) return

        val now = System.currentTimeMillis()
        if (now - lastClickTimestamp < 650L) return

        val root = rootInActiveWindow ?: return

        // Evaluate Pickup / Drop / Fare filters if enabled
        val pickupOn = prefs.getBoolean("pickup_limit_on", true)
        val dropOn = prefs.getBoolean("drop_limit_on", false)
        val fareOn = prefs.getBoolean("fare_limit_on", true)
        val parcelOnly = prefs.getBoolean("parcel_mode_on", false)

        if (pickupOn || dropOn || fareOn || parcelOnly) {
            val allTexts = mutableListOf<String>()
            collectAllTexts(root, allTexts)
            val fullScreenText = allTexts.joinToString(" ").lowercase(Locale.US)

            if (parcelOnly && !fullScreenText.contains("parcel") && !fullScreenText.contains("delivery") && !fullScreenText.contains("courier")) {
                return
            }

            if (fareOn) {
                val minFare = prefs.getString("fare_rs", "20")?.toDoubleOrNull() ?: 20.0
                val detectedFare = extractFirstRupeeAmount(fullScreenText)
                if (detectedFare != null && detectedFare < minFare) {
                    return
                }
            }

            val distances = extractAllKmValues(fullScreenText)
            if (pickupOn && distances.isNotEmpty()) {
                val maxPickup = prefs.getString("pickup_km", "1.0")?.toDoubleOrNull() ?: 1.0
                if (distances[0] > maxPickup) return
            }
            if (dropOn && distances.size >= 2) {
                val maxDrop = prefs.getString("drop_km", "4.0")?.toDoubleOrNull() ?: 4.0
                if (distances[1] > maxDrop) return
            }
        }

        val acceptNode = findAcceptNode(root) ?: return
        var clicked = acceptNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!clicked) {
            var parent = acceptNode.parent
            while (parent != null && !clicked) {
                if (parent.isClickable) {
                    clicked = parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                parent = parent.parent
            }
        }
        if (!clicked) {
            clicked = tapNodeCenterGesture(acceptNode)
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

    private fun findAcceptNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val txt = node.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val combined = "$txt $desc"

        val isAcceptMatch = (
            combined.contains("accept") ||
            combined.contains("confirm order") ||
            combined.contains("accept ride") ||
            combined.contains("accept order") ||
            combined.contains("स्वीर") ||
            combined.contains("एक्सेप्ट")
        ) && !combined.contains("accepted") && !combined.contains("auto accept")

        if (isAcceptMatch && node.isVisibleToUser) {
            return node
        }

        for (i in 0 until node.childCount) {
            val found = findAcceptNode(node.getChild(i))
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
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 25L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectAllTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            collectAllTexts(node.getChild(i), out)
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

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        try {
            serviceTts?.stop()
            serviceTts?.shutdown()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
