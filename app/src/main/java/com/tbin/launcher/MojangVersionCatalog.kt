package com.tbin.launcher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GameVersion(val id: String, val type: String, val url: String)

class MojangVersionCatalog {
    @Volatile private var cache: List<GameVersion> = emptyList()

    suspend fun load(force: Boolean = false): List<GameVersion> = withContext(Dispatchers.IO) {
        if (!force && cache.isNotEmpty()) return@withContext cache
        val connection = (URL("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 20000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "TBIN-LAUNCHER/0.1 Android")
        }
        try {
            val code = connection.responseCode
            check(code in 200..299) { "Mojang HTTP $code" }
            val json = connection.inputStream.bufferedReader().use { it.readText() }
            val array = JSONObject(json).getJSONArray("versions")
            cache = buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(GameVersion(item.getString("id"), item.getString("type"), item.getString("url")))
                }
            }
            cache
        } finally {
            connection.disconnect()
        }
    }
}
