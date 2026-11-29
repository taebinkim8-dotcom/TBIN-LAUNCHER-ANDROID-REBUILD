package com.tbin.launcher

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

data class InstallProgress(val phase: String, val completed: Int, val total: Int, val currentFile: String) {
    val fraction: Float get() = if (total <= 0) 0f else completed.toFloat() / total
}
data class InstallResult(val versionId: String, val gameDirectory: File, val clientJar: File, val libraryCount: Int, val assetCount: Int, val bytesDownloaded: Long)

class MinecraftInstaller(context: Context) {
    private val root = File(context.applicationContext.filesDir, "minecraft").apply { mkdirs() }
    private val permits = Semaphore(3)
    @Volatile private var downloadedBytes = 0L

    suspend fun install(versionId: String, onProgress: (InstallProgress) -> Unit = {}): InstallResult =
        withContext(Dispatchers.IO) {
            require(versionId.matches(Regex("^[A-Za-z0-9._-]{1,64}$"))) { "Invalid version ID" }
            downloadedBytes = 0L
            val versionDir = File(root, "versions/$versionId").apply { mkdirs() }
            val metadataFile = File(versionDir, "$versionId.json")
            val manifest = JSONObject(fetchText(MANIFEST_URL))
            val versions = manifest.getJSONArray("versions")
            var metadataUrl: String? = null
            for (i in 0 until versions.length()) {
                val item = versions.getJSONObject(i)
                if (item.getString("id") == versionId) { metadataUrl = item.getString("url"); break }
            }
            val versionJson = JSONObject(fetchText(metadataUrl ?: error("Version $versionId not found")))
            writeAtomic(metadataFile, versionJson.toString())
            val client = versionJson.getJSONObject("downloads").getJSONObject("client")
            val clientFile = File(versionDir, "$versionId.jar")
            val tasks = mutableListOf<Task>()
            tasks += Task(client.getString("url"), clientFile, client.optString("sha1"), client.optLong("size"), "client.jar")

            val libs = versionJson.optJSONArray("libraries")
            if (libs != null) for (i in 0 until libs.length()) {
                val lib = libs.getJSONObject(i)
                if (!allowed(lib)) continue
                val artifact = lib.optJSONObject("downloads")?.optJSONObject("artifact") ?: continue
                val path = artifact.optString("path")
                if (path.isBlank() || path.startsWith("/") || path.split("/").any { it == ".." }) continue
                tasks += Task(artifact.getString("url"), File(root, "libraries/$path"), artifact.optString("sha1"), artifact.optLong("size"), "lib/$path")
            }

            var assetCount = 0
            val indexInfo = versionJson.optJSONObject("assetIndex")
            if (indexInfo != null) {
                val indexId = indexInfo.optString("id", versionId)
                val indexFile = File(root, "assets/indexes/$indexId.json")
                downloadBatch(listOf(Task(indexInfo.getString("url"), indexFile, indexInfo.optString("sha1"), indexInfo.optLong("size"), "asset-index")), "Asset index", onProgress)
                val objects = JSONObject(indexFile.readText()).getJSONObject("objects")
                assetCount = objects.length()
                val keys = objects.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    val obj = objects.getJSONObject(name)
                    val hash = obj.getString("hash")
                    if (!hash.matches(Regex("^[a-fA-F0-9]{40}$"))) continue
                    val rel = "${hash.substring(0, 2)}/$hash"
                    tasks += Task("https://resources.download.minecraft.net/$rel", File(root, "assets/objects/$rel"), hash, obj.optLong("size"), "asset/$name")
                }
            }
            downloadBatch(tasks, "Game files", onProgress)
            InstallResult(versionId, root, clientFile, libs?.length() ?: 0, assetCount, downloadedBytes)
        }

    private data class Task(val url: String, val target: File, val sha1: String, val size: Long, val label: String)

    private suspend fun downloadBatch(tasks: List<Task>, phase: String, callback: (InstallProgress) -> Unit) = coroutineScope {
        val done = AtomicInteger()
        tasks.map { task -> async(Dispatchers.IO) {
            permits.withPermit {
                if (!valid(task)) download(task)
                callback(InstallProgress(phase, done.incrementAndGet(), tasks.size, task.label))
            }
        } }.awaitAll()
    }

    private fun download(task: Task) {
        task.target.parentFile?.mkdirs()
        val temp = File(task.target.parentFile, task.target.name + ".part")
        temp.delete()
        val conn = (URL(task.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TBIN-LAUNCHER/0.2 Android")
        }
        try {
            check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode}: ${task.label}" }
            conn.inputStream.use { input ->
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n); downloadedBytes += n }
                }
            }
            if (task.size > 0) check(temp.length() == task.size) { "Size mismatch: ${task.label}" }
            if (task.sha1.isNotBlank()) check(hash(temp).equals(task.sha1, true)) { "SHA-1 mismatch: ${task.label}" }
            if (task.target.exists()) task.target.delete()
            check(temp.renameTo(task.target)) { "Cannot finalize ${task.label}" }
        } catch (t: Throwable) { temp.delete(); throw t } finally { conn.disconnect() }
    }

    private fun valid(task: Task): Boolean {
        if (!task.target.isFile) return false
        if (task.size > 0 && task.target.length() != task.size) return false
        if (task.sha1.isNotBlank() && !hash(task.target).equals(task.sha1, true)) return false
        return task.size > 0 || task.sha1.isNotBlank()
    }

    private fun hash(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000
            setRequestProperty("User-Agent", "TBIN-LAUNCHER/0.2 Android")
        }
        try { check(conn.responseCode in 200..299) { "Metadata HTTP ${conn.responseCode}" }; return conn.inputStream.bufferedReader().use { it.readText() } }
        finally { conn.disconnect() }
    }

    private fun writeAtomic(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".part")
        tmp.writeText(text)
        if (file.exists()) file.delete()
        check(tmp.renameTo(file)) { "Cannot save metadata" }
    }

    private fun allowed(lib: JSONObject): Boolean {
        val rules = lib.optJSONArray("rules") ?: return true
        var allow = false
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            val os = rule.optJSONObject("os")?.optString("name")
            if (os == null || os == "linux" || os == "android") allow = rule.optString("action") == "allow"
        }
        return allow
    }

    companion object { private const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json" }
}
