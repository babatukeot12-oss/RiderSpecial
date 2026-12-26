package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

object RiderSyncHelper {

    private const val ONLINE_WINDOW_MS = 3 * 60 * 1000L // 3 मिनट के अंदर एक्टिव = असली Online

    data class RiderRow(
        val key: String,
        val phone: String,
        val name: String,
        val vehicle: String = "Bike",
        val photoUrl: String = "",
        val validityDays: Int = 0,
        val referralCount: Int = 0,
        val isBlocked: Boolean = false,
        val isOnline: Boolean = false
    )

    private val db by lazy { FirebaseDatabase.getInstance().reference }

    // 1. सभी राइडर्स (असली Online heartbeat के साथ, बिना फ़ेक ऑनलाइन)
    fun listenAllRiders(onResult: (List<RiderRow>) -> Unit) {
        db.child("captain_smart_pro").child("riders")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val now = System.currentTimeMillis()
                    val mapByPhone = LinkedHashMap<String, RiderRow>()

                    for (child in snapshot.children) {
                        val isDeleted = child.child("isDeleted").getValue(Boolean::class.java)
                            ?: child.child("deleted").getValue(Boolean::class.java)
                            ?: false
                        if (isDeleted) continue

                        val rawKey = child.key.orEmpty().trim()
                        val rawPhone = child.child("phone").getValue(String::class.java) ?: rawKey
                        val phone = normalizePhone(rawPhone)
                        if (phone.isEmpty()) continue

                        val name = child.child("name").getValue(String::class.java)
                            ?: child.child("riderName").getValue(String::class.java)
                            ?: phone

                        val vehicle = child.child("vehicle").getValue(String::class.java)
                            ?: child.child("vehicleType").getValue(String::class.java)
                            ?: child.child("vehicleLabel").getValue(String::class.java)
                            ?: "Bike"

                        val photoUrl = child.child("photoUrl").getValue(String::class.java)
                            ?: child.child("avatarUrl").getValue(String::class.java)
                            ?: ""

                        val validity = readIntFlexible(child, "validityDays", "validity", "days")
                            .coerceIn(0, 365)

                        val referralCount = readIntFlexible(child, "referralCount", "referrals")
                            .coerceAtLeast(0)

                        val isBlocked = child.child("isBlocked").getValue(Boolean::class.java)
                            ?: child.child("blocked").getValue(Boolean::class.java)
                            ?: false

                        val rawOnline = child.child("isOnline").getValue(Boolean::class.java)
                            ?: child.child("online").getValue(Boolean::class.java)
                            ?: false

                        val lastActive = readLongFlexible(
                            child,
                            "lastActiveAt",
                            "lastSeenAt",
                            "heartbeatAt",
                            "updatedAt"
                        )

                        // अगर heartbeat मौजूद है तो ताज़ा होने पर ही Online; वरना rawOnline पर फ़ॉलबैक
                        val realOnline = !isBlocked && when {
                            lastActive > 0L -> rawOnline && (now - lastActive) <= ONLINE_WINDOW_MS
                            else -> rawOnline
                        }

                        val row = RiderRow(
                            key = rawKey,
                            phone = phone,
                            name = name,
                            vehicle = vehicle,
                            photoUrl = photoUrl,
                            validityDays = validity,
                            referralCount = referralCount,
                            isBlocked = isBlocked,
                            isOnline = realOnline
                        )

                        val existing = mapByPhone[phone]
                        if (existing == null || (existing.name == existing.phone && name != phone)) {
                            mapByPhone[phone] = row
                        }
                    }

                    onResult(mapByPhone.values.toList())
                }

                override fun onCancelled(error: DatabaseError) {
                    onResult(emptyList())
                }
            })
    }

    // राइडर ऐप से अपना लाइव heartbeat भेजने के लिए
    fun pushRiderHeartbeat(riderKey: String, isOnline: Boolean) {
        if (riderKey.isBlank()) return
        val updates = mapOf<String, Any>(
            "isOnline" to isOnline,
            "online" to isOnline,
            "lastActiveAt" to System.currentTimeMillis()
        )
        db.child("captain_smart_pro").child("riders").child(riderKey).updateChildren(updates)
    }

    // 1b. नाम या मोबाइल नंबर से फ़िल्टर
    fun filterRiders(all: List<RiderRow>, query: String): List<RiderRow> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all
        val normQ = normalizePhone(q)
        return all.filter { row ->
            row.name.lowercase().contains(q) ||
                row.phone.contains(q) ||
                (normQ.isNotEmpty() && row.phone.contains(normQ))
        }
    }

    // 1c. चुने हुए मोबाइल नंबरों के आधार पर कई राइडर
    fun selectRiders(all: List<RiderRow>, selectedPhones: Set<String>): List<RiderRow> {
        val normalizedSet = selectedPhones.map { normalizePhone(it) }.toSet()
        return all.filter { normalizePhone(it.phone) in normalizedSet }
    }

    // 2. वैलिडिटी सुरक्षित सेट (सिर्फ़ एडमिन एक्शन पर)
    fun setExactValidityDays(
        riderKey: String,
        exactDays: Int,
        onDone: (Boolean) -> Unit = {}
    ) {
        val safeDays = exactDays.coerceIn(0, 365)
        val updates = mapOf<String, Any>(
            "validityDays" to safeDays,
            "validity" to safeDays,
            "validityLockedAt" to System.currentTimeMillis()
        )
        db.child("captain_smart_pro").child("riders").child(riderKey)
            .updateChildren(updates)
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // 2b. Block / Unblock
    fun setRiderBlocked(riderKey: String, blocked: Boolean, onDone: (Boolean) -> Unit = {}) {
        val updates = mapOf<String, Any>(
            "isBlocked" to blocked,
            "blocked" to blocked,
            "isOnline" to if (blocked) false else true,
            "updatedAt" to System.currentTimeMillis()
        )
        db.child("captain_smart_pro").child("riders").child(riderKey)
            .updateChildren(updates)
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // 2c. Permanent Delete (दोबारा आने पर उसी नंबर से नया Free Trial मिल सके)
    fun deleteRiderPermanently(riderKey: String, phone: String, onDone: (Boolean) -> Unit = {}) {
        val normPhone = normalizePhone(phone)
        val now = System.currentTimeMillis()
        if (normPhone.isNotEmpty()) {
            db.child("captain_smart_pro").child("deleted_riders").child(normPhone).setValue(
                mapOf(
                    "deletedAt" to now,
                    "freshTrialEligible" to true
                )
            )
        }
        db.child("captain_smart_pro").child("riders").child(riderKey)
            .removeValue()
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // 3. config से सोशल लिंक्स
    fun listenSocialLinks(onResult: (Map<String, String>) -> Unit) {
        db.child("captain_smart_pro").child("config")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    fun pick(vararg keys: String): String {
                        for (k in keys) {
                            val v = snapshot.child(k).getValue(String::class.java)?.trim().orEmpty()
                            if (v.isNotEmpty()) return v
                        }
                        return ""
                    }

                    val links = mapOf(
                        "facebook" to pick("facebook", "facebookUrl"),
                        "whatsapp" to pick("whatsapp", "whatsappUrl"),
                        "youtube" to pick("youtube", "youtubeUrl"),
                        "telegram" to pick("telegram", "telegramUrl"),
                        "instagram" to pick("instagramUrl", "instagram"),
                        "twitter" to pick("twitterUrl", "twitter")
                    )
                    onResult(links)
                }

                override fun onCancelled(error: DatabaseError) {
                    onResult(emptyMap())
                }
            })
    }

    // 4. लिंक खोलने का सुरक्षित तरीका
    fun openSocialLink(context: Context, rawUrl: String) {
        var url = rawUrl.trim()
        if (url.isEmpty()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://$url"
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
        }
    }

    fun normalizePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 10) digits.takeLast(10) else digits
    }

    private fun readIntFlexible(snap: DataSnapshot, vararg keys: String): Int {
        for (k in keys) {
            val v = snap.child(k).value
            when (v) {
                is Long -> return v.toInt()
                is Int -> return v
                is String -> v.toIntOrNull()?.let { return it }
            }
        }
        return 0
    }

    private fun readLongFlexible(snap: DataSnapshot, vararg keys: String): Long {
        for (k in keys) {
            val v = snap.child(k).value
            when (v) {
                is Long -> return v
                is Int -> return v.toLong()
                is String -> v.toLongOrNull()?.let { return it }
            }
        }
        return 0L
    }
}
