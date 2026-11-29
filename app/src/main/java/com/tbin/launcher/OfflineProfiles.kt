package com.tbin.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class OfflineProfile(
    val id: String,
    val username: String,
    val uuid: String,
    val createdAt: Long
)

class OfflineProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tbin_offline_profiles", Context.MODE_PRIVATE)

    fun all(): List<OfflineProfile> {
        val raw = prefs.getString("profiles", "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(OfflineProfile(
                        id = o.getString("id"),
                        username = o.getString("username"),
                        uuid = o.getString("uuid"),
                        createdAt = o.optLong("createdAt")
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun selectedId(): String? = prefs.getString("selected_id", null)

    fun selected(): OfflineProfile? {
        val id = selectedId()
        return all().firstOrNull { it.id == id } ?: all().firstOrNull()
    }

    @Synchronized
    fun create(username: String): OfflineProfile {
        val clean = username.trim()
        require(USERNAME.matches(clean)) {
            "Tên người chơi phải dài 3–16 ký tự, chỉ gồm chữ cái, số và dấu gạch dưới."
        }
        require(all().none { it.username.equals(clean, ignoreCase = true) }) {
            "Tên người chơi này đã tồn tại trên thiết bị."
        }
        val profile = OfflineProfile(
            id = UUID.randomUUID().toString(),
            username = clean,
            uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:$clean").toByteArray(Charsets.UTF_8)).toString(),
            createdAt = System.currentTimeMillis()
        )
        save(all() + profile)
        prefs.edit().putString("selected_id", profile.id).apply()
        return profile
    }

    @Synchronized
    fun rename(id: String, username: String): OfflineProfile {
        val clean = username.trim()
        require(USERNAME.matches(clean)) { "Tên phải dài 3–16 ký tự, chỉ gồm chữ cái, số và dấu gạch dưới." }
        require(all().none { it.id != id && it.username.equals(clean, ignoreCase = true) }) {
            "Tên người chơi này đã tồn tại trên thiết bị."
        }
        val updated = all().map { p ->
            if (p.id == id) p.copy(
                username = clean,
                uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:$clean").toByteArray(Charsets.UTF_8)).toString()
            ) else p
        }
        val result = updated.firstOrNull { it.id == id } ?: error("Không tìm thấy hồ sơ.")
        save(updated)
        return result
    }

    @Synchronized
    fun select(id: String) {
        require(all().any { it.id == id }) { "Hồ sơ không tồn tại." }
        prefs.edit().putString("selected_id", id).apply()
    }

    @Synchronized
    fun delete(id: String) {
        val remaining = all().filterNot { it.id == id }
        save(remaining)
        if (selectedId() == id) {
            prefs.edit().putString("selected_id", remaining.firstOrNull()?.id).apply()
        }
    }

    private fun save(profiles: List<OfflineProfile>) {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(JSONObject().put("id", p.id).put("username", p.username)
                .put("uuid", p.uuid).put("createdAt", p.createdAt))
        }
        prefs.edit().putString("profiles", array.toString()).apply()
    }

    companion object {
        private val USERNAME = Regex("^[A-Za-z0-9_]{3,16}$")
    }
}
