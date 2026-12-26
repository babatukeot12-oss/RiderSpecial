package com.riderspecial.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

object RiderSyncHelper {

    data class RiderRow(
        val key: String,
        val phone: String,
        val name: String,
        val validityDays: Int,
        val isOnline: Boolean
    )

    private val db by lazy { FirebaseDatabase.getInstance().reference }

    // 1. सभी राइडर्स बिना फ़िल्टर/गायब हुए पढ़ें (नए जुड़ने वाले भी अपने-आप शामिल होंगे)
    fun listenAllRiders(onResult: (List<RiderRow>) -> Unit) {
        db.child("captain_smart_pro").child("riders")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val mapByPhone = linkedMapOf<String, RiderRow>()
                    for (child in snapshot.children) {
                        val rawKey = child.key.orEmpty().trim()
                        val phone = normalizePhone(
                            child.child("phone").getValue(String::class.java) ?: rawKey
                        )
                        if (phone.isEmpty()) continue

                        val name = child.child("name").getValue(String::class.java)
                            ?: child.child("riderName").getValue(String::class.java)
                            ?: phone
                        val validity = readIntFlexible(child, "validityDays", "validity", "days")
                        val online = child.child("isOnline").getValue(Boolean::class.java)
                            ?: child.child("online").getValue(Boolean::class.java)
                            ?: false

                        val row = RiderRow(rawKey, phone, name, validity, online)
                        val existing = mapByPhone[phone]
                        if (existing == null || existing.name == existing.phone) {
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

    // 1b. नाम या मोबाइल नंबर से राइडर चुनने/खोजने के लिए फ़िल्टर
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

    // 1c. चुने हुए मोबाइल नंबरों के आधार पर कई राइडर एक साथ चुनें
    fun selectRiders(all: List<RiderRow>, selectedPhones: Set<String>): List<RiderRow> {
        val normalizedSet = selectedPhones.map { normalizePhone(it) }.toSet()
        return all.filter { normalizePhone(it.phone) in normalizedSet }
    }

    // 2. वैलिडिटी को 99 या ऑटो-बढ़ने से रोकने के लिए सुरक्षित सेट (सिर्फ़ एडमिन एक्शन पर)
    fun setExactValidityDays(riderKey: String, exactDays: Int, onDone: (Boolean) -> Unit = {}) {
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

    // 3. config से दोनों की-नाम (facebook / facebookUrl आदि) पढ़कर राइडर व एडमिन दोनों में दें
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

    // 4. लिंक खोलने का सुरक्षित तरीका (Facebook वीडियो/रील पर भी खाली क्रैश नहीं होगा)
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
        return if (digits.length > 10) digits.takeLast(10) else digits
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
}
