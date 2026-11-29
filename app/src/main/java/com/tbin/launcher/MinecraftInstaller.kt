package com.tbin.launcher

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class InstallProgress(
    val phase: String,
    val completed: Int,
    val total: Int,
    val currentFile: String,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L
) {
    val fraction: Float get() = if (total <= 0) 0f else completed.toFloat() / total
}

data class InstallResult(val versionId: String, val gameDirectory: File, val clientJar: File, val libraryCount: Int, val assetCount: Int, val bytesDownloaded: Long, val nativeReport: AndroidNativeReport)

class MinecraftInstaller(context: Context) {
    private val root = File(context.applicationContext.filesDir, "minecraft").apply { mkdirs() }
    private val permits = Semaphore(3)
    private val downloadedBytes = AtomicLong(0L)

    suspend fun install(versionId: String, onProgress: (InstallProgress) -> Unit = {}): InstallResult = withContext(Dispatchers.IO) {
        require(versionId.matches(Regex("^[A-Za-z0-9._-]{1,64}$")) && versionId != "." && versionId != ".." && !versionId.contains("..")) { "Invalid version ID" }
        downloadedBytes.set(0L)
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

        val libraries = versionJson.optJSONArray("libraries")
        val nativeArchives = mutableListOf<File>()
        if (libraries != null) for (i in 0 until libraries.length()) {
            val library = libraries.getJSONObject(i)
            if (!MojangLibraryRules.isAllowed(library.optJSONArray("rules"))) continue
            val downloads = library.optJSONObject("downloads")
            val artifact = downloads?.optJSONObject("artifact")
            if (artifact != null) {
                val path = artifact.optString("path")
                if (path.isNotBlank() && !path.startsWith("/") && path.split("/").none { it == ".." }) {
                    tasks += Task(artifact.getString("url"), File(root, "libraries/$path"), artifact.optString("sha1"), artifact.optLong("size"), "lib/$path")
                }
            }
            val androidNative = AndroidNativeInstaller.findAndroidArm64Classifier(library)
            if (androidNative != null) {
                val path = androidNative.optString("path")
                if (path.isNotBlank() && !path.startsWith("/") && path.split("/").none { it == ".." }) {
                    val nativeFile = File(root, "libraries/$path")
                    tasks += Task(androidNative.getString("url"), nativeFile, androidNative.optString("sha1"), androidNative.optLong("size"), "android-native/$path")
                    nativeArchives += nativeFile
                }
            }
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
                val objectInfo = objects.getJSONObject(name)
                val hash = objectInfo.getString("hash")
                if (!hash.matches(Regex("^[a-fA-F0-9]{40}$"))) continue
                val relative = hash.substring(0, 2) + "/" + hash
                tasks += Task("https://resources.download.minecraft.net/$relative", File(root, "assets/objects/$relative"), hash, objectInfo.optLong("size"), "asset/$name")
            }
        }

        val uniqueTasks = tasks.distinctBy { it.target.absolutePath }
        val expectedBytes = uniqueTasks.filterNot { valid(it.target, it) }.sumOf { task ->
            val partial = File(task.target.parentFile, task.target.name + ".part")
            (task.size.coerceAtLeast(0L) - if (partial.isFile) partial.length() else 0L).coerceAtLeast(0L)
        }
        val reserveBytes = if (expectedBytes == 0L) 0L else minOf(256L * 1024L * 1024L, maxOf(32L * 1024L * 1024L, expectedBytes / 20L))
        val requiredWithReserve = expectedBytes + reserveBytes
        check(root.usableSpace >= requiredWithReserve) { "Not enough free storage. Required download plus 256 MB reserve: " + formatBytes(requiredWithReserve) }
        downloadBatch(uniqueTasks, "Game files", onProgress)
        val nativeReport = AndroidNativeInstaller.extract(versionId, nativeArchives.filter { it.isFile }, root)
        InstallResult(versionId, root, clientFile, libraries?.length() ?: 0, assetCount, downloadedBytes.get(), nativeReport)
    }

    private data class Task(val url: String, val target: File, val sha1: String, val size: Long, val label: String)

    private suspend fun downloadBatch(tasks: List<Task>, phase: String, callback: (InstallProgress) -> Unit) = coroutineScope {
        val completed = AtomicInteger(0)
        val totalBytes = tasks.sumOf { it.size.coerceAtLeast(0L) }
        tasks.chunked(100).forEach { batch ->
            batch.map { task -> async(Dispatchers.IO) {
                permits.withPermit {
                    if (!valid(task.target, task)) download(task)
                    callback(InstallProgress(phase, completed.incrementAndGet(), tasks.size, task.label, downloadedBytes.get(), totalBytes))
                }
            } }.awaitAll()
        }
    }

    private suspend fun download(task: Task) {
        require(task.size > 0L || task.sha1.isNotBlank()) { "Mojang metadata has no size or SHA-1 for " + task.label }
        task.target.parentFile?.mkdirs()
        val temp = File(task.target.parentFile, task.target.name + ".part")
        if (valid(temp, task)) { moveAtomic(temp, task.target); return }
        if (task.size > 0L && temp.length() > task.size) temp.delete()
        val context = currentCoroutineContext()
        val offset = if (temp.isFile) temp.length() else 0L
        val connection = (checkedUrl(task.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TBIN Launcher/0.3 Android")
            if (offset > 0L) setRequestProperty("Range", "bytes=" + offset + "-")
        }
        try {
            val code = connection.responseCode
            checkTrustedFinalUrl(connection.url)
            if (code == 416) {
                if (valid(temp, task)) { moveAtomic(temp, task.target); return }
                temp.delete()
                throw IOException("The server rejected the partial download. Retry this file.")
            }
            check(code == 200 || code == 206) { "HTTP $code: " + task.label }
            val append = offset > 0L && code == 206
            if (append) {
                val range = connection.getHeaderField("Content-Range") ?: ""
                check(range.startsWith("bytes " + offset + "-")) { "Invalid Content-Range while resuming " + task.label }
            }
            connection.inputStream.use { input ->
                FileOutputStream(temp, append).buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        context.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloadedBytes.addAndGet(count.toLong())
                    }
                    output.flush()
                }
            }
            if (task.size > 0L && temp.length() != task.size) { temp.delete(); throw IOException("Size mismatch for " + task.label) }
            if (task.sha1.isNotBlank() && !hash(temp).equals(task.sha1, ignoreCase = true)) { temp.delete(); throw IOException("SHA-1 mismatch for " + task.label) }
            moveAtomic(temp, task.target)
        } catch (cancelled: CancellationException) {
            // Keep the .part file so the next install attempt can request an HTTP Range resume.
            throw cancelled
        } catch (failure: Throwable) {
            if (task.size > 0L && temp.exists() && temp.length() > task.size) temp.delete()
            throw failure
        } finally { connection.disconnect() }
    }

    private fun valid(file: File, task: Task): Boolean {
        if (!file.isFile || (task.size <= 0L && task.sha1.isBlank())) return false
        if (task.size > 0L && file.length() != task.size) return false
        if (task.sha1.isNotBlank() && !hash(file).equals(task.sha1, ignoreCase = true)) return false
        return true
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchText(rawUrl: String): String {
        val connection = (checkedUrl(rawUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true
            requestMethod = "GET"; setRequestProperty("User-Agent", "TBIN Launcher/0.3 Android")
        }
        try {
            val code = connection.responseCode
            checkTrustedFinalUrl(connection.url)
            check(code in 200..299) { "Metadata HTTP $code" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
    }

    private fun checkedUrl(raw: String): URL {
        val url = URL(raw)
        check(url.protocol.equals("https", ignoreCase = true)) { "Only HTTPS Mojang downloads are allowed" }
        check(url.host.lowercase() in TRUSTED_HOSTS) { "Untrusted Minecraft download host: " + url.host }
        return url
    }

    private fun checkTrustedFinalUrl(url: URL) {
        check(url.protocol.equals("https", ignoreCase = true) && url.host.lowercase() in TRUSTED_HOSTS) { "Mojang download redirected to an untrusted host" }
    }

    private fun writeAtomic(file: File, text: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".part")
        temp.writeText(text)
        moveAtomic(temp, file)
    }

    private fun moveAtomic(source: File, target: File) {
        target.parentFile?.mkdirs()
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun formatBytes(bytes: Long): String = "%.1f MB".format(bytes.toDouble() / (1024.0 * 1024.0))

    companion object {
        private const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        private val TRUSTED_HOSTS = setOf("piston-meta.mojang.com", "launcher.mojang.com", "libraries.minecraft.net", "resources.download.minecraft.net")
    }
}
