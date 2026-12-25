package com.riderspecial.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

object AutoAcceptGateConfig {
    @Volatile var isPlanActive: Boolean = false
    @Volatile var autoAcceptEnabled: Boolean = false
    @Volatile var parcelOnlyMode: Boolean = false
    @Volatile var ttsEnabled: Boolean = true
    @Volatile var maxPickupKm: Double = 50.0
    @Volatile var maxDropKm: Double = 100.0
    @Volatile var minFareRupees: Int = 50
}

data class RideLogEntry(
    val pickup: String,
    val drop: String,
    val distanceKm: Double,
    val fareRupees: Int,
    val acceptedAtMillis: Long
)

class CaptainSmartAccessibilityService : AccessibilityService(), TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isRetrying = false
    private var retryStep = 0
    private var lastSpokenKey = ""

    private val historyLogs = mutableListOf<RideLogEntry>()

    private val acceptKeywords = listOf(
        "accept", "confirm", "swipe to accept", "slide to accept", "book",
        "स्वीकार", "कन्फर्म", "पुष्टि करें", "राइड स्वीकार",
        "গ্রহণ", "নিশ্চিত", "স্বীকার",
        "ஏற்க", "உறுதி",
        "అంగీకరించు", "నిర్ధారించు",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ", "ದೃಢೀಕರಿಸಿ",
        "സ്വീകരിക്കുക", "സ്ഥിരീകരിക്കുക",
        "स्वीकारा", "पुष्टी",
        "સ્વીકારો", "ખાતરી",
        "ਸਵੀਕਾਰ ਕਰੋ", "ਪੁਸ਼ਟੀ"
    )

    private val retryRunnable = object : Runnable {
        override fun run() {
            if (!AutoAcceptGateConfig.isPlanActive || !AutoAcceptGateConfig.autoAcceptEnabled) {
                stopRetryLoop()
                return
            }

            val root = rootInActiveWindow
            if (root == null) {
                scheduleNextRetry()
                return
            }

            val screenText = collectScreenText(root)
            if (AutoAcceptGateConfig.parcelOnlyMode && !screenText.lowercase(Locale.ROOT).contains("parcel")) {
                scheduleNextRetry()
                return
            }

            val fare = extractFare(screenText)
            val dist = extractDistanceKm(screenText)
            if (!passesRules(fare, dist)) {
                scheduleNextRetry()
                return
            }

            val targetNode = findAcceptNode(root)
            if (targetNode != null) {
                val bounds = Rect()
                targetNode.getBoundsInScreen(bounds)
                val clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                    dispatchTapGesture(bounds)

                if (clicked) {
                    recordHistory(screenText, dist, fare)
                    speak("Ride accepted")
                    stopRetryLoop()
                    return
                }
            }

            scheduleNextRetry()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ttsReady = true
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (!AutoAcceptGateConfig.isPlanActive) {
            stopRetryLoop()
            announceOnce("locked", "Plan khatam hai. Recharge karein.")
            return
        }

        if (!AutoAcceptGateConfig.autoAcceptEnabled) {
            stopRetryLoop()
            return
        }

        val root = rootInActiveWindow ?: return
        val screenText = collectScreenText(root)

        if (AutoAcceptGateConfig.parcelOnlyMode && !screenText.lowercase(Locale.ROOT).contains("parcel")) {
            return
        }

        val fare = extractFare(screenText)
        val dist = extractDistanceKm(screenText)
        if (!passesRules(fare, dist)) return

        retryStep = 0
        if (!isRetrying) {
            isRetrying = true
            mainHandler.removeCallbacks(retryRunnable)
            mainHandler.post(retryRunnable)
        }
    }

    private fun scheduleNextRetry() {
        retryStep += 1
        val delayMs: Long = when (retryStep) {
            1 -> 0L
            2 -> 1000L
            3 -> 2000L
            4 -> 3000L
            else -> 12000L
        }
        mainHandler.removeCallbacks(retryRunnable)
        mainHandler.postDelayed(retryRunnable, delayMs)
    }

    private fun stopRetryLoop() {
        isRetrying = false
        retryStep = 0
        mainHandler.removeCallbacks(retryRunnable)
    }

    private fun passesRules(fare: Int, distKm: Double): Boolean {
        if (AutoAcceptGateConfig.minFareRupees > 0 && fare > 0 && fare < AutoAcceptGateConfig.minFareRupees) {
            return false
        }
        val effectiveCap = maxOf(AutoAcceptGateConfig.maxPickupKm, AutoAcceptGateConfig.maxDropKm)
        if (distKm > 0.0 && effectiveCap > 0.0 && distKm > effectiveCap) {
            return false
        }
        return true
    }

    private fun findAcceptNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val text = (node.text?.toString() ?: node.contentDescription?.toString() ?: "")
            .lowercase(Locale.ROOT)
            .trim()

        if (text.isNotEmpty() && acceptKeywords.any { text.contains(it) }) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 20 && rect.height() > 20) {
                return node
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findAcceptNode(child)
            if (found != null) return found
        }

        return null
    }

    private fun dispatchTapGesture(bounds: Rect): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (bounds.isEmpty) return false
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 25L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectScreenText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        node.text?.let { sb.append(it).append(' ') }
        node.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            sb.append(collectScreenText(child)).append(' ')
        }
        return sb.toString()
    }

    private fun extractFare(text: String): Int {
        val regex = Regex("""(?:₹|rs\.?|inr)\s*(\d+)""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }.toList()
        if (matches.isEmpty()) return 0
        return matches.maxOrNull() ?: 0
    }

    private fun extractDistanceKm(text: String): Double {
        val regex = Regex("""(\d+(?:\.\d+)?)\s*km""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).mapNotNull { it.groupValues.getOrNull(1)?.toDoubleOrNull() }.toList()
        if (matches.isEmpty()) return 0.0
        return matches.maxOrNull() ?: 0.0
    }

    private fun recordHistory(rawText: String, distKm: Double, fare: Int) {
        val clean = rawText.replace(Regex("""\s+"""), " ").trim()
        val entry = RideLogEntry(
            pickup = "Pickup",
            drop = clean.take(60).ifBlank { "Ride" },
            distanceKm = distKm,
            fareRupees = fare,
            acceptedAtMillis = System.currentTimeMillis()
        )
        historyLogs.add(0, entry)
        if (historyLogs.size > 200) historyLogs.removeAt(historyLogs.lastIndex)
    }

    private fun announceOnce(key: String, msg: String) {
        if (lastSpokenKey == key) return
        lastSpokenKey = key
        speak(msg)
    }

    private fun speak(msg: String) {
        if (!AutoAcceptGateConfig.ttsEnabled || !ttsReady) return
        tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "csp_tts")
    }

    override fun onInterrupt() {
        stopRetryLoop()
    }

    override fun onDestroy() {
        stopRetryLoop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
