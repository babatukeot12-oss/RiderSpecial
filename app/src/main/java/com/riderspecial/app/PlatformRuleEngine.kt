package com.riderspecial.app

import java.util.Locale

data class AdminSyncRules(
    val upiId: String = "captain.smart@upi",
    val price1M: Int = 49,
    val discount1M: Int = 0,
    val price2M: Int = 89,
    val discount2M: Int = 10,
    val price3M: Int = 129,
    val discount3M: Int = 20,
    val referBonusDays: Int = 5,
    val trialDays: Int = 1
)

data class PlanQuote(
    val label: String,
    val daysToAdd: Int,
    val basePrice: Int,
    val discountPercent: Int,
    val finalPrice: Int
)

object PlatformRuleEngine {

    private val acceptKeywords = listOf(
        "accept", "accept ride", "accept order", "take ride",
        "स्वीकार", "राइड स्वीकार", "ऑर्डर स्वीकार",
        "গ্রহণ", "গ্ৰহণ", "স্বীকাৰ",
        "ஏற்க", "ஏற்றுக்கொள்", "பயணத்தை ஏற்க",
        "అంగీకరించు", "రైడ్ అంగీకరించు",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ", "ಅಂಗೀಕರಿಸಿ",
        "അംഗീകരിക്കുക", "സ്വീകരിക്കുക",
        "स्वीकारा", "मान्य करा",
        "સ્વીકારો", "મંજૂર કરો",
        "ਸਵੀਕਾਰ ਕਰੋ"
    )

    fun sanitizePhoneKey(phone: String, fallbackDeviceId: String = ""): String {
        val digits = phone.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else fallbackDeviceId
    }

    fun isRapidoPlatform(platform: String): Boolean {
        val p = platform.trim().lowercase(Locale.ROOT)
        return p == "rapido" || p.contains("rapido")
    }

    fun isValidOriginalRide(fare: Int, platform: String, verifiedOriginal: Boolean): Boolean {
        return verifiedOriginal && fare >= 0 && isRapidoPlatform(platform)
    }

    fun computeReferralBonusMs(bonusDays: Int, hasReferrer: Boolean): Long {
        if (!hasReferrer) return 0L
        return bonusDays.coerceAtLeast(0) * 24L * 3600_000L
    }

    fun buildPlanQuotes(rules: AdminSyncRules): List<PlanQuote> {
        fun calc(base: Int, discount: Int): Int {
            val safeDiscount = discount.coerceIn(0, 90)
            return (base.coerceAtLeast(0) * (100 - safeDiscount)) / 100
        }
        return listOf(
            PlanQuote("1 Month Plan", 30, rules.price1M, rules.discount1M, calc(rules.price1M, rules.discount1M)),
            PlanQuote("2 Month Plan", 60, rules.price2M, rules.discount2M, calc(rules.price2M, rules.discount2M)),
            PlanQuote("3 Month Plan", 90, rules.price3M, rules.discount3M, calc(rules.price3M, rules.discount3M))
        )
    }

    fun isExpiredByHours(timestampMs: Long, ttlHours: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (timestampMs <= 0L) return false
        return (nowMs - timestampMs) >= ttlHours.coerceAtLeast(1) * 3600_000L
    }

    fun isRideHistoryExpired12h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 12, nowMs)

    fun isDirectChatExpired12h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 12, nowMs)

    fun isGroupChatExpired24h(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        isExpiredByHours(timestampMs, 24, nowMs)

    fun formatValidityRemaining(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val remHours = ((expiresAtMs - nowMs) / 3600_000L).coerceAtLeast(0L)
        return "${remHours / 24L}d ${remHours % 24L}h"
    }

    fun shouldAcceptRide(
        pickupKm: Double,
        dropKm: Double,
        fareWithTip: Int,
        pickupFilterOn: Boolean,
        maxPickupKm: Double,
        dropFilterOn: Boolean,
        maxDropKm: Double,
        minFareFilterOn: Boolean,
        minFare: Int
    ): Boolean {
        if (pickupFilterOn && maxPickupKm > 0.0 && pickupKm > maxPickupKm) return false
        if (dropFilterOn && maxDropKm > 0.0 && dropKm > maxDropKm) return false
        if (minFareFilterOn && fareWithTip < minFare) return false
        return true
    }

    fun isAcceptButtonText(rawLabel: String): Boolean {
        val clean = rawLabel.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return false
        return acceptKeywords.any { kw -> clean == kw || clean.contains(kw) }
    }

    fun retryUntilAccepted(maxAttempts: Int = 60, tryOnce: (attempt: Int) -> Boolean): Boolean {
        val limit = maxAttempts.coerceIn(1, 200)
        for (attempt in 1..limit) {
            if (tryOnce(attempt)) return true
        }
        return false
    }
}
