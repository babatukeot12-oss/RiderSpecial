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

object PlatformRuleEngine {
    const val ENGINE_VERSION = "2.0.21-rapido"

    private val acceptLabels = listOf(
        "accept", "accept ride", "स्वीकार", "स्वीकार करें", "গ্রহণ", "গ্রহণ কৰক"
    )

    fun isAcceptButtonText(label: String): Boolean {
        val clean = label.trim().lowercase(Locale.ROOT)
        return acceptLabels.any { clean == it || clean.contains(it) }
    }

    fun computeDiscountedPrice(basePrice: Int, discountPercent: Int): Int {
        val safeOff = discountPercent.coerceIn(0, 90)
        return (basePrice.coerceAtLeast(0) * (100 - safeOff)) / 100
    }
}
