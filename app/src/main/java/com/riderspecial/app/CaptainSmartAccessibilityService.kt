package com.captain.smartpro // अपने प्रोजेक्ट के package से मैच रखें

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern
import kotlin.math.ceil

class CaptainSmartAccessibilityService : AccessibilityService(), TextToSpeech.OnInitListener {

    companion object {
        private const val PREFS_NAME = "captain_smart_prefs"
        private const val KEY_AUTO_ACCEPT_ENABLED = "auto_accept_enabled"
        private const val KEY_FILTER_PICKUP_LOC_ENABLED = "filter_pickup_loc_enabled"
        private const val KEY_FILTER_PICKUP_ENABLED = "filter_pickup_enabled"
        private const val KEY_FILTER_DROP_ENABLED = "filter_drop_enabled"
        private const val KEY_FILTER_FARE_ENABLED = "filter_fare_enabled"
        private const val KEY_FILTER_PARCEL_ENABLED = "filter_parcel_enabled"
        private const val KEY_MAX_PICKUP_KM = "max_pickup_km"
        private const val KEY_MAX_DROP_KM = "max_drop_km"
        private const val KEY_MIN_FARE = "min_fare"
        private const val KEY_APP_LANG = "app_language"
        private const val KEY_RIDER_APPROVED = "rider_approved"
        private const val KEY_RIDER_NAME = "rider_name"
        private const val KEY_RIDE_HISTORY_JSON = "ride_history_json"

        private const val RETRY_STEP_MS = 0.01
        private const val MAX_RETRY_DELAY_MS = 18L
        private const val DEDUP_WINDOW_MS = 900L
        private const val MAX_HISTORY_ITEMS = 200

        private val ACCEPT_KEYWORDS = listOf(
            // English
            "accept", "accept ride", "accept order", "take ride", "confirm", "book",
            // Hindi / Hinglish
            "स्वीकार", "स्वीकार करें", "एक्सेप्ट", "राइड लें", "बुकिंग लें",
            // Assamese / Bengali
            "গ্ৰহণ", "গ্রহণ", "গ্রহণ করুন", "একসেপ্ট",
            // Tamil / Telugu / Kannada / Malayalam
            "ஏற்க", "ஏற்றுக்கொள்", "అంగీకరించు", "ಒಪ್ಪಿಕೊಳ್ಳಿ", "അംഗീകരിക്കുക",
            // Marathi / Gujarati / Punjabi
            "स्वीकारा", "સ્વીકારો", "ਸਵੀਕਾਰ ਕਰੋ"
        )

        private val PARCEL_KEYWORDS = listOf(
            "parcel", "package", "delivery", "पार्सल", "डिलीवरी", "পার্শ্বল", "பார்சல்"
        )

        @Volatile
        var lastAcceptedSignature: String? = null
        @Volatile
        var lastAcceptedAtMs: Long = 0L
    }

    private data class RideDetails(
        val pickupLocation: String,
        val dropLocation: String,
        val pickupKm: Float?,
        val dropKm: Float?,
        val fareAmount: Float?,
        val rawTexts: List<String>
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val isProcessing = AtomicBoolean(false)
    private val isRetryScheduled = AtomicBoolean(false)

    @Volatile
    private var retryStepIndex = 0L

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingTtsMessage: String? = null

    private val retryRunnable = object : Runnable {
        override fun run() {
            isRetryScheduled.set(false)
            evaluateCurrentWindow("retry_loop")
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        initTts()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            applyTtsLocaleFromPrefs()
            pendingTtsMessage?.let { msg ->
                pendingTtsMessage = null
                speakNow(msg)
            }
        }
    }

    private fun initTts() {
        if (tts == null) {
            try {
                tts = TextToSpeech(applicationContext, this)
            } catch (_: Exception) {
                ttsReady = false
            }
        }
    }

    private fun applyTtsLocaleFromPrefs() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lang = prefs.getString(KEY_APP_LANG, "hi")?.lowercase(Locale.ROOT) ?: "hi"
        val locale = when {
            lang.startsWith("ta") -> Locale("ta", "IN")
            lang.startsWith("bn") -> Locale("bn", "IN")
            lang.startsWith("as") -> Locale("as", "IN")
            lang.startsWith("en") -> Locale.ENGLISH
            else -> Locale("hi", "IN")
        }
        try {
            val res = tts?.setLanguage(locale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale("hi", "IN")
            }
        } catch (_: Exception) {
        }
    }

    private fun speakNow(text: String) {
        if (!ttsReady || tts == null) {
            pendingTtsMessage = text
            initTts()
            return
        }
        try {
            applyTtsLocaleFromPrefs()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ride_accepted_${System.currentTimeMillis()}")
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                retryStepIndex = 0L
                evaluateCurrentWindow("event_${event.eventType}")
            }
        }
    }

    private fun evaluateCurrentWindow(source: String) {
        if (!isProcessing.compareAndSet(false, true)) {
            scheduleEscalatingRetry()
            return
        }

        try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val autoAcceptOn = prefs.getBoolean(KEY_AUTO_ACCEPT_ENABLED, false)
            val riderApproved = prefs.getBoolean(KEY_RIDER_APPROVED, true)
            if (!autoAcceptOn || !riderApproved) return

            val root = try {
                rootInActiveWindow
            } catch (_: Exception) {
                null
            } ?: return

            try {
                val collectedTexts = ArrayList<String>(48)
                var acceptNode: AccessibilityNodeInfo? = null
                var acceptBounds: Rect? = null

                findAcceptCandidate(root, collectedTexts) { node, rect ->
                    if (acceptNode == null) {
                        acceptNode = node
                        acceptBounds = rect
                    }
                }

                val targetNode = acceptNode ?: return
                val targetRect = acceptBounds ?: Rect().also { targetNode.getBoundsInScreen(it) }
                if (targetRect.isEmpty()) return

                val details = parseRideDetails(collectedTexts)
                val screenText = collectedTexts.joinToString(" | ").lowercase(Locale.ROOT)
                if (!matchesRules(prefs, screenText, details)) return

                val signature = "${targetRect.centerX()}_${targetRect.centerY()}_${details.fareAmount}_${details.pickupKm}_${details.dropKm}"
                val now = System.currentTimeMillis()
                if (signature == lastAcceptedSignature && (now - lastAcceptedAtMs) < DEDUP_WINDOW_MS) {
                    scheduleEscalatingRetry()
                    return
                }

                val clicked = dispatchInstantTap(targetNode, targetRect)
                if (clicked) {
                    retryStepIndex = 0L
                    lastAcceptedSignature = signature
                    lastAcceptedAtMs = now
                    saveRideHistory(prefs, details, now)
                    speakNow(buildAcceptedSpeech(prefs, details))
                } else {
                    scheduleEscalatingRetry()
                }
            } finally {
                safeRecycle(root)
            }
        } catch (_: Exception) {
            scheduleEscalatingRetry()
        } finally {
            isProcessing.set(false)
        }
    }

    private fun findAcceptCandidate(
        node: AccessibilityNodeInfo,
        texts: MutableList<String>,
        onFound: (AccessibilityNodeInfo, Rect) -> Unit
    ) {
        val textVal = node.text?.toString()?.trim().orEmpty()
        val descVal = node.contentDescription?.toString()?.trim().orEmpty()
        if (textVal.isNotEmpty()) texts.add(textVal)
        if (descVal.isNotEmpty()) texts.add(descVal)

        val combined = "$textVal $descVal".lowercase(Locale.ROOT)
        val isAcceptMatch = ACCEPT_KEYWORDS.any { kw -> combined.contains(kw) }

        if (isAcceptMatch && (node.isClickable || node.parent?.isClickable == true)) {
            val clickableNode = if (node.isClickable) node else node.parent
            val rect = Rect()
            clickableNode?.getBoundsInScreen(rect)
            if (clickableNode != null && !rect.isEmpty()) {
                onFound(clickableNode, rect)
            }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = try {
                node.getChild(i)
            } catch (_: Exception) {
                null
            } ?: continue
            try {
                findAcceptCandidate(child, texts, onFound)
            } finally {
                safeRecycle(child)
            }
        }
    }

    private fun parseRideDetails(texts: List<String>): RideDetails {
        val joinedLower = texts.joinToString(" | ").lowercase(Locale.ROOT)

        var pickupLoc = ""
        var dropLoc = ""
        for (line in texts) {
            val l = line.lowercase(Locale.ROOT)
            if (pickupLoc.isEmpty() && (l.contains("pickup") || l.contains("pick up") || l.contains("पिकअप") || l.contains("from"))) {
                pickupLoc = line
            }
            if (dropLoc.isEmpty() && (l.contains("drop") || l.contains("drop off") || l.contains("ड्रॉप") || l.contains("to "))) {
                dropLoc = line
            }
        }
        if (pickupLoc.isEmpty() && texts.size >= 2) pickupLoc = texts[0]
        if (dropLoc.isEmpty() && texts.size >= 3) dropLoc = texts[1]

        val pickupKm = extractKm(joinedLower, listOf("pickup", "pick", "पिकअप", "away"))
        val dropKm = extractKm(joinedLower, listOf("drop", "trip", "ड्रॉप", "total"))
        val fareAmount = extractTotalAmount(joinedLower)

        return RideDetails(
            pickupLocation = pickupLoc.ifEmpty { "N/A" },
            dropLocation = dropLoc.ifEmpty { "N/A" },
            pickupKm = pickupKm,
            dropKm = dropKm,
            fareAmount = fareAmount,
            rawTexts = texts
        )
    }

    private fun matchesRules(
        prefs: android.content.SharedPreferences,
        screenText: String,
        details: RideDetails
    ): Boolean {
        val pickupLocEnabled = prefs.getBoolean(KEY_FILTER_PICKUP_LOC_ENABLED, true)
        val pickupKmEnabled = prefs.getBoolean(KEY_FILTER_PICKUP_ENABLED, false)
        val dropKmEnabled = prefs.getBoolean(KEY_FILTER_DROP_ENABLED, false)
        val fareEnabled = prefs.getBoolean(KEY_FILTER_FARE_ENABLED, false)
        val parcelEnabled = prefs.getBoolean(KEY_FILTER_PARCEL_ENABLED, false)

        val anyNumericFilterEnabled = pickupKmEnabled || dropKmEnabled || fareEnabled

        // सभी फ़िल्टर OFF होने पर आने वाली राइड बिना रोके सीधे accept
        if (!parcelEnabled && !anyNumericFilterEnabled) {
            return true
        }

        // Parcel Mode ON है:
        // - यदि Pickup km / Drop km / Fare में से कोई भी ON है, तो उन सभी के साथ ही Parcel राइड accept होगी।
        // - यदि सब OFF हैं, तो Parcel राइड सीधे accept होगी।
        if (parcelEnabled) {
            val hasParcelKeyword = PARCEL_KEYWORDS.any { screenText.contains(it) }
            if (!hasParcelKeyword) return false
            if (!anyNumericFilterEnabled) return true
        }

        if (pickupLocEnabled && details.pickupLocation.isBlank()) {
            return false
        }

        if (pickupKmEnabled) {
            val maxPickupKm = prefs.getFloat(KEY_MAX_PICKUP_KM, 1.0f)
            val pKm = details.pickupKm
            if (pKm == null || pKm > maxPickupKm) return false
        }

        if (dropKmEnabled) {
            val maxDropKm = prefs.getFloat(KEY_MAX_DROP_KM, 2.0f)
            val dKm = details.dropKm
            if (dKm == null || dKm > maxDropKm) return false
        }

        if (fareEnabled) {
            val minFare = prefs.getFloat(KEY_MIN_FARE, 20.0f)
            val fare = details.fareAmount
            if (fare == null || fare < minFare) return false
        }

        return true
    }

    private fun extractKm(text: String, contextHints: List<String>): Float? {
        val pattern = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:km|kms|किमी)")
        val matcher = pattern.matcher(text)
        var fallback: Float? = null
        while (matcher.find()) {
            val value = matcher.group(1)?.toFloatOrNull() ?: continue
            if (fallback == null) fallback = value
            val start = (matcher.start() - 25).coerceAtLeast(0)
            val window = text.substring(start, matcher.start())
            if (contextHints.any { window.contains(it) }) {
                return value
            }
        }
        return fallback
    }

    private fun extractTotalAmount(text: String): Float? {
        val currencyPattern = Pattern.compile("(?:₹|rs\\.?|inr)\\s*(\\d+(?:\\.\\d+)?)")
        val matcher = currencyPattern.matcher(text)
        val amounts = ArrayList<Float>()
        while (matcher.find()) {
            matcher.group(1)?.toFloatOrNull()?.let { amounts.add(it) }
        }
        if (amounts.isEmpty()) return null

        val plusPattern = Pattern.compile("\\+\\s*(?:₹|rs\\.?|inr)?\\s*(\\d+(?:\\.\\d+)?)")
        val plusMatcher = plusPattern.matcher(text)
        var bonusTotal = 0f
        while (plusMatcher.find()) {
            plusMatcher.group(1)?.toFloatOrNull()?.let { bonusTotal += it }
        }

        val maxBase = amounts.maxOrNull() ?: return null
        return if (bonusTotal > 0f && amounts.size == 1) maxBase + bonusTotal else maxBase
    }

    private fun saveRideHistory(
        prefs: android.content.SharedPreferences,
        details: RideDetails,
        timestampMs: Long
    ) {
        try {
            val riderName = prefs.getString(KEY_RIDER_NAME, "Rider").orEmpty()
            val existingArray = try {
                JSONArray(prefs.getString(KEY_RIDE_HISTORY_JSON, "[]"))
            } catch (_: Exception) {
                JSONArray()
            }

            val entry = JSONObject().apply {
                put("timestampMs", timestampMs)
                put("riderName", riderName)
                put("pickupLocation", details.pickupLocation)
                put("dropLocation", details.dropLocation)
                put("pickupKm", details.pickupKm ?: JSONObject.NULL)
                put("dropKm", details.dropKm ?: JSONObject.NULL)
                put("amount", details.fareAmount ?: JSONObject.NULL)
            }

            val updatedArray = JSONArray().apply {
                put(entry)
                for (i in 0 until existingArray.length()) {
                    if (length() >= MAX_HISTORY_ITEMS) break
                    put(existingArray.get(i))
                }
            }

            prefs.edit().putString(KEY_RIDE_HISTORY_JSON, updatedArray.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun dispatchInstantTap(node: AccessibilityNodeInfo, rect: Rect): Boolean {
        val actionClicked = try {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (_: Exception) {
            false
        }

        val gestureDispatched = try {
            val path = Path().apply {
                moveTo(rect.exactCenterX(), rect.exactCenterY())
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 1L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }

        return actionClicked || gestureDispatched
    }

    private fun buildAcceptedSpeech(prefs: android.content.SharedPreferences, details: RideDetails): String {
        val lang = prefs.getString(KEY_APP_LANG, "hi")?.lowercase(Locale.ROOT) ?: "hi"
        val amtText = details.fareAmount?.let { "₹${it.toInt()}" } ?: ""
        return when {
            lang.startsWith("ta") -> "ரைடு ஏற்கப்பட்டது $amtText"
            lang.startsWith("bn") -> "রাইড গ্রহণ করা হয়েছে $amtText"
            lang.startsWith("as") -> "ৰাইড গ্ৰহণ কৰা হ'ল $amtText"
            lang.startsWith("en") -> "Ride accepted $amtText"
            else -> "राइड एक्सेप्ट हो गई $amtText"
        }.trim()
    }

    private fun scheduleEscalatingRetry() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_AUTO_ACCEPT_ENABLED, false)) return
        if (isRetryScheduled.compareAndSet(false, true)) {
            val delayMs = computeNextRetryDelayMs()
            mainHandler.postDelayed(retryRunnable, delayMs)
        }
    }

    private fun computeNextRetryDelayMs(): Long {
        val currentStep = retryStepIndex
        retryStepIndex = (retryStepIndex + 1L).coerceAtMost(10_000L)
        val exactMs = currentStep * RETRY_STEP_MS
        if (exactMs < 1.0) return 0L
        return ceil(exactMs).toLong().coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    private fun safeRecycle(node: AccessibilityNodeInfo?) {
        try {
            @Suppress("DEPRECATION")
            node?.recycle()
        } catch (_: Exception) {
        }
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacks(retryRunnable)
        isRetryScheduled.set(false)
        retryStepIndex = 0L
    }

    override fun onUnbind(intent: Intent?): Boolean {
        mainHandler.removeCallbacks(retryRunnable)
        isRetryScheduled.set(false)
        retryStepIndex = 0L
        shutdownTts()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(retryRunnable)
        isRetryScheduled.set(false)
        retryStepIndex = 0L
        shutdownTts()
        super.onDestroy()
    }

    private fun shutdownTts() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        } finally {
            tts = null
            ttsReady = false
        }
    }
}
