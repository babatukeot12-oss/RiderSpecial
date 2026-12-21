package com.riderspecial.app

import java.util.Locale

data class RapidoDispatchRules(
    val onlyRapido: Boolean = true,
    val autoAcceptEnabled: Boolean = true,
    val openRideMode: Boolean = false,
    val parcelMode: Boolean = false,
    val pickupFilterEnabled: Boolean = false,
    val maxPickupKm: Double = 100.0,
    val dropFilterEnabled: Boolean = false,
    val maxDropKm: Double = 100.0,
    val fareFilterEnabled: Boolean = false,
    val minFareInr: Int = 50,
    val maxFareInr: Int = 5000,
    val ttsEnabled: Boolean = true,
    val retryMaxAttempts: Int = 25,
    val retryDelayMs: Long = 35L
)

data class RapidoRideCandidate(
    val rideId: String,
    val platform: String = "Rapido",
    val pickupPlace: String = "Dibrugarh Town",
    val dropPlace: String = "AMCH",
    val pickupKm: Double = 0.0,
    val dropKm: Double = 0.0,
    val fareInr: Int = 0,
    val isParcel: Boolean = false,
    val buttonLabel: String = ""
)

data class AdminSyncRules(
    val upiId: String = "captain.smart@upi",
    val price1M: Int = 49,
    val discount1M: Int = 0,
    val price2M: Int = 89,
    val discount2M: Int = 10,
    val price3M: Int = 129,
    val discount3M: Int = 20,
    val referBonusDays: Int = 5,
    val trialDays: Int = 1,
    val pinnedNotice: String = "",
    val groupOnlyAdminCanSend: Boolean = false,
    val adminCallRecording: Boolean = true,
    val language: String = "English"
)

data class RuleEvaluationResult(
    val shouldAccept: Boolean,
    val reason: String,
    val normalizedPlatform: String = "Rapido"
)

data class PlanQuote(
    val label: String,
    val basePrice: Int,
    val discountPercent: Int,
    val finalPrice: Int,
    val durationDays: Int
)

object PlatformRuleEngine {

    private const val HOUR_MS = 3600_000L
    private const val DAY_MS = 24L * HOUR_MS

    // Multi-language Accept keywords for Rapido (English + Indian languages)
    private val acceptLabels = listOf(
        "accept", "accept ride", "accept order", "accept now", "got it", "take ride",
        "स्वीकार", "स्वीकार करें", "मानें", "राइड स्वीकार",
        "গ্রহণ", "গ্রহণ কৰক", "গ্ৰহণ", "গ্ৰহণ কৰক", "স্বীকার", "স্বীকার করুন",
        "स्वीकार करा", "अंगीकारा",
        "అంగీకరించండి", "ఆమోదించు",
        "ஏற்கவும்", "ஏற்றுக்கொள்",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ", "ಸ್ವೀಕರಿಸಿ",
        "സ്വീകരിക്കുക",
        "સ્વીકારો",
        "ਸਵੀਕਾਰ ਕਰੋ",
        "ଗ୍ରହଣ କରନ୍ତୁ",
        "قبول", "قبول کریں"
    )

    private val parcelKeywords = listOf(
        "parcel", "delivery", "package", "पार्सल", "ডেলিভারি", "পার্সেল"
    )

    fun isRapidoPlatform(platform: String): Boolean {
        val p = platform.trim().lowercase(Locale.ROOT)
        return p == "rapido" || p.contains("rapido")
    }

    fun isAcceptButtonText(label: String): Boolean {
        val clean = label.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return false
        return acceptLabels.any { clean == it || clean.contains(it) }
    }

    fun isParcelRide(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return false
        return parcelKeywords.any { clean.contains(it) }
    }

    fun evaluateRapidoRide(
        candidate: RapidoRideCandidate,
        rules: RapidoDispatchRules,
        hasActiveSubscription: Boolean,
        isBlocked: Boolean
    ): RuleEvaluationResult {
        if (isBlocked) return RuleEvaluationResult(false, "RIDER_BLOCKED")
        if (!hasActiveSubscription) return RuleEvaluationResult(false, "SUBSCRIPTION_EXPIRED")
        if (!rules.autoAcceptEnabled) return RuleEvaluationResult(false, "AUTO_ACCEPT_OFF")

        if (rules.onlyRapido && !isRapidoPlatform(candidate.platform)) {
            return RuleEvaluationResult(false, "PLATFORM_NOT_RAPIDO")
        }

        if (candidate.isParcel && !rules.parcelMode) {
            return RuleEvaluationResult(false, "PARCEL_MODE_OFF")
        }

        // Open Ride Mode: accept any matching Accept button regardless of distance/fare
        if (rules.openRideMode) {
            val labelOk = candidate.buttonLabel.isBlank() || isAcceptButtonText(candidate.buttonLabel)
            return if (labelOk) {
                RuleEvaluationResult(true, "OPEN_RIDE_MODE_MATCH")
            } else {
                RuleEvaluationResult(false, "LABEL_MISMATCH")
            }
        }

        if (rules.pickupFilterEnabled && candidate.pickupKm > rules.maxPickupKm) {
            return RuleEvaluationResult(false, "PICKUP_KM_EXCEEDED")
        }
        if (rules.dropFilterEnabled && candidate.dropKm > rules.maxDropKm) {
            return RuleEvaluationResult(false, "DROP_KM_EXCEEDED")
        }
        if (rules.fareFilterEnabled) {
            if (candidate.fareInr < rules.minFareInr) return RuleEvaluationResult(false, "FARE_BELOW_MIN")
            if (candidate.fareInr > rules.maxFareInr) return RuleEvaluationResult(false, "FARE_ABOVE_MAX")
        }

        return RuleEvaluationResult(true, "RULES_MATCHED")
    }

    fun retryUntilAccepted(
        maxAttempts: Int,
        delayMs: Long,
        attemptClick: () -> Boolean
    ): Pair<Boolean, Int> {
        val limit = maxAttempts.coerceIn(1, 100)
        val waitMs = delayMs.coerceIn(5L, 250L)
        var tries = 0
        while (tries < limit) {
            tries += 1
            if (attemptClick()) {
                return true to tries
            }
            try {
                Thread.sleep(waitMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        return false to tries
    }

    fun computeDiscountedPrice(basePrice: Int, discountPercent: Int): Int {
        val safeBase = basePrice.coerceAtLeast(0)
        val safeOff = discountPercent.coerceIn(0, 90)
        return (safeBase * (100 - safeOff)) / 100
    }

    fun buildPlanQuotes(admin: AdminSyncRules): List<PlanQuote> = listOf(
        PlanQuote(
            label = "1 Month Plan",
            basePrice = admin.price1M,
            discountPercent = admin.discount1M,
            finalPrice = computeDiscountedPrice(admin.price1M, admin.discount1M),
            durationDays = 30
        ),
        PlanQuote(
            label = "2 Month Plan",
            basePrice = admin.price2M,
            discountPercent = admin.discount2M,
            finalPrice = computeDiscountedPrice(admin.price2M, admin.discount2M),
            durationDays = 60
        ),
        PlanQuote(
            label = "3 Month Plan",
            basePrice = admin.price3M,
            discountPercent = admin.discount3M,
            finalPrice = computeDiscountedPrice(admin.price3M, admin.discount3M),
            durationDays = 90
        )
    )

    fun computeReferralBonusMs(bonusDays: Int, hasReferrer: Boolean): Long {
        if (!hasReferrer) return 0L
        return bonusDays.coerceAtLeast(0) * DAY_MS
    }

    fun formatValidityRemaining(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = (expiresAtMs - nowMs).coerceAtLeast(0L)
        val totalHours = diff / HOUR_MS
        val days = totalHours / 24L
        val hours = totalHours % 24L
        return "${days}d ${hours}h"
    }

    fun isExpiredByHours(timestampMs: Long, ttlHours: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (timestampMs <= 0L) return false
        val ttlMs = ttlHours.coerceAtLeast(1) * HOUR_MS
        return (nowMs - timestampMs) >= ttlMs
    }

    fun isRideHistoryExpired12h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 12, nowMs)

    fun isDirectChatExpired12h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 12, nowMs)

    fun isGroupChatExpired24h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 24, nowMs)

    fun isValidOriginalRide(fareInr: Int, platform: String, verifiedOriginal: Boolean): Boolean {
        return verifiedOriginal && fareInr >= 0 && isRapidoPlatform(platform)
    }

    fun sanitizePhoneKey(phone: String, fallbackDeviceId: String): String {
        val digits = phone.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else fallbackDeviceId
    }
}
