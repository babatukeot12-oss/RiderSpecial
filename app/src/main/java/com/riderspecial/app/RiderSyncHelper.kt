package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

object RiderSyncHelper {

    private const val ONLINE_WINDOW_MS = 3 * 60 * 1000L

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

    // 1. सभी राइडर्स (root `riders` + fallback `captain_smart_pro/riders`, असली Online heartbeat के साथ)
    fun listenAllRiders(onResult: (List<RiderRow>) -> Unit) {
        val rootRidersRef = db.child("riders")
        val legacyRidersRef = db.child("captain_smart_pro").child("riders")

        var rootSnapshot: DataSnapshot? = null
        var legacySnapshot: DataSnapshot? = null

        fun emitMerged() {
            val now = System.currentTimeMillis()
            val mapByPhone = LinkedHashMap<String, RiderRow>()

            fun ingest(snap: DataSnapshot?, preferOverExisting: Boolean) {
                if (snap == null) return
                for (child in snap.children) {
                    val isDeleted = child.child("isDeleted").getValue(Boolean::class.java)
                        ?: child.child("deleted").getValue(Boolean::class.java)
                        ?: false
                    if (isDeleted) continue

                    val rawKey = child.key.orEmpty().trim()
                    val rawPhone = child.child("mobile").getValue(String::class.java)
                        ?: child.child("phone").getValue(String::class.java)
                        ?: child.child("riderId").getValue(String::class.java)
                        ?: rawKey
                    val phone = normalizePhone(rawPhone)
                    if (phone.isEmpty()) continue

                    val name = child.child("fullName").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: child.child("name").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: child.child("riderName").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: phone

                    val vehicle = child.child("vehicleType").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: child.child("vehicle").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: child.child("vehicleLabel").getValue(String::class.java)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "Bike"

                    val photoUrl = child.child("photoUrl").getValue(String::class.java)?.trim().orEmpty()
                        .ifBlank { child.child("avatarUrl").getValue(String::class.java)?.trim().orEmpty() }
                        .ifBlank { child.child("photoB64").getValue(String::class.java)?.trim().orEmpty() }

                    val explicitValidity = readIntFlexible(child, "validityDays", "validity", "days")
                    val validity = if (explicitValidity > 0) {
                        explicitValidity.coerceIn(0, 365)
                    } else {
                        val trialStart = readLongFlexible(child, "trialStart", "trialStartedAt")
                        if (trialStart > 0L) {
                            val elapsedDays = ((now - trialStart) / (24L * 60L * 60L * 1000L)).toInt()
                            (7 - elapsedDays).coerceIn(0, 365)
                        } else {
                            0
                        }
                    }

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
                        "lastSeen",
                        "locationUpdatedAt",
                        "heartbeatAt",
                        "updatedAt"
                    )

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
                    if (existing == null || preferOverExisting || (existing.name == existing.phone && name != phone)) {
                        mapByPhone[phone] = row
                    }
                }
            }

            ingest(legacySnapshot, preferOverExisting = false)
            ingest(rootSnapshot, preferOverExisting = true)
            onResult(mapByPhone.values.toList())
        }

        rootRidersRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                rootSnapshot = snapshot
                emitMerged()
            }

            override fun onCancelled(error: DatabaseError) {
                emitMerged()
            }
        })

        legacyRidersRef.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                legacySnapshot = snapshot
                emitMerged()
            }

            override fun onCancelled(error: DatabaseError) {
                emitMerged()
            }
        })
    }

    fun pushRiderHeartbeat(riderKey: String, isOnline: Boolean) {
        if (riderKey.isBlank()) return
        val now = System.currentTimeMillis()
        val updates = mapOf<String, Any>(
            "isOnline" to isOnline,
            "online" to isOnline,
            "lastActiveAt" to now,
            "lastSeen" to now
        )
        db.child("riders").child(riderKey).updateChildren(updates)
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
        val now = System.currentTimeMillis()
        val updates = mapOf<String, Any>(
            "validityDays" to safeDays,
            "validity" to safeDays,
            "validityLockedAt" to now
        )
        db.child("riders").child(riderKey).updateChildren(updates)
        db.child("captain_smart_pro").child("riders").child(riderKey)
            .updateChildren(updates)
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // 2b. Block / Unblock
    fun setRiderBlocked(riderKey: String, blocked: Boolean, onDone: (Boolean) -> Unit = {}) {
        val now = System.currentTimeMillis()
        val updates = mapOf<String, Any>(
            "isBlocked" to blocked,
            "blocked" to blocked,
            "isOnline" to !blocked,
            "online" to !blocked,
            "updatedAt" to now
        )
        db.child("riders").child(riderKey).updateChildren(updates)
        db.child("captain_smart_pro").child("riders").child(riderKey)
            .updateChildren(updates)
            .addOnCompleteListener { onDone(it.isSuccessful) }
    }

    // 2c. Permanent Delete (दोबारा आने पर उसी नंबर से नया Free Trial मिल सके)
    fun deleteRiderPermanently(riderKey: String, phone: String, onDone: (Boolean) -> Unit = {}) {
        val normPhone = normalizePhone(phone)
        val now = System.currentTimeMillis()
        if (normPhone.isNotEmpty()) {
            val marker = mapOf(
                "deletedAt" to now,
                "freshTrialEligible" to true
            )
            db.child("captain_smart_pro").child("deleted_riders").child(normPhone).setValue(marker)
            db.child("deleted_riders").child(normPhone).setValue(marker)
        }
        db.child("riders").child(riderKey).removeValue()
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

    // 3b. दोनों कीज़ में एक साथ सोशल लिंक सेव (ताकि कुछ देर बाद हटे नहीं)
    fun saveSocialLinks(links: Map<String, String>, onDone: (Boolean) -> Unit = {}) {
        fun clean(key: String): String = links[key]?.trim().orEmpty()
        val fb = clean("facebook")
        val wa = clean("whatsapp")
        val yt = clean("youtube")
        val tg = clean("telegram")
        val ig = clean("instagram")
        val tw = clean("twitter")

        val updates = mapOf<String, Any>(
            "facebook" to fb,
            "facebookUrl" to fb,
            "whatsapp" to wa,
            "whatsappUrl" to wa,
            "youtube" to yt,
            "youtubeUrl" to yt,
            "telegram" to tg,
            "telegramUrl" to tg,
            "instagram" to ig,
            "instagramUrl" to ig,
            "twitter" to tw,
            "twitterUrl" to tw
        )
        db.child("captain_smart_pro").child("config")
            .updateChildren(updates)
            .addOnCompleteListener { onDone(it.isSuccessful) }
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
