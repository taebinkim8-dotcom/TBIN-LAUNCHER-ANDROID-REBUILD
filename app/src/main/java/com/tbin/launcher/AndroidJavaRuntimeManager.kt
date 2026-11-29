package com.tbin.launcher

import android.content.Context
import android.os.Build
import android.system.Os
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

 data class RuntimeInstallProgress(val phase: String, val downloadedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0L) 0f else (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

data class RuntimeInstallResult(val home: File, val javaExecutable: File, val jvmLibrary: File, val sha256: String)

/** Downloads the upstream Android ARM64 OpenJDK 21 package and installs it atomically. */
class AndroidJavaRuntimeManager(context: Context) {
    private val appContext = context.applicationContext
    private val runtimeRoot = File(appContext.filesDir, "runtime")
    private val archive = File(runtimeRoot, "cache/jre21-android-arm64.tar.xz")
    private val target = File(runtimeRoot, "Java-21")
    private val previous = File(runtimeRoot, "Java-21.previous")
    private val staging = File(runtimeRoot, "Java-21.staging")

    suspend fun installJava21Arm64(onProgress: (RuntimeInstallProgress) -> Unit = {}): RuntimeInstallResult = withContext(Dispatchers.IO) {
        check(Build.SUPPORTED_ABIS.contains("arm64-v8a")) { "This build currently installs Java 21 ARM64 only." }
        runtimeRoot.mkdirs()
        val requiredSpace = EXPECTED_SIZE + 512L * 1024L * 1024L
        check(runtimeRoot.usableSpace >= requiredSpace) { "Need at least 512 MB free plus the 28 MB runtime archive." }
        if (!isValidArchive(archive)) downloadArchive(onProgress)
        check(isValidArchive(archive)) { "Runtime archive SHA-256 verification failed." }

        staging.deleteRecursively()
        staging.mkdirs()
        try {
            onProgress(RuntimeInstallProgress("Extracting Java 21 ARM64", 0L, EXPECTED_SIZE))
            extractTarXz(archive, staging)
            val releaseFile = File(staging, "release")
            check(releaseFile.isFile) { "Runtime package is missing its release metadata." }
            val releaseText = releaseFile.readText()
            check(releaseText.contains("JAVA_VERSION=\"21")) { "Downloaded runtime is not Java 21." }
            check(releaseText.contains("OS_ARCH=\"aarch64\"")) { "Downloaded runtime is not AArch64." }
            val java = File(staging, "bin/java")
            check(java.isFile) { "Runtime package is missing bin/java." }
            java.setExecutable(true, false)
            val jvm = listOf(
                File(staging, "lib/server/libjvm.so"),
                File(staging, "lib/aarch64/server/libjvm.so"),
                File(staging, "jre/lib/aarch64/server/libjvm.so")
            ).firstOrNull { it.isFile } ?: error("Runtime package is missing libjvm.so.")

            previous.deleteRecursively()
            if (target.exists()) check(target.renameTo(previous)) { "Could not preserve the previous Java runtime." }
            if (!staging.renameTo(target)) {
                if (previous.exists()) previous.renameTo(target)
                error("Could not activate the new Java runtime.")
            }
            archive.delete()
            RuntimeInstallResult(target, File(target, "bin/java"), File(target, jvm.relativeTo(staging).path), EXPECTED_SHA256)
        } catch (failure: Throwable) {
            staging.deleteRecursively()
            throw failure
        }
    }

    private suspend fun downloadArchive(onProgress: (RuntimeInstallProgress) -> Unit) {
        archive.parentFile?.mkdirs()
        val temp = File(archive.parentFile, archive.name + ".part")
        if (temp.length() > EXPECTED_SIZE) temp.delete()
        val offset = if (temp.isFile) temp.length() else 0L
        val connection = (URL(ARCHIVE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 45000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TBIN Launcher/0.4 Android")
            if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val status = connection.responseCode
            if (status == 416 && offset > 0L) {
                temp.delete()
                throw IOException("The runtime server rejected the partial download. The partial file was discarded; retry.")
            }
            val finalUrl = connection.url
            check(finalUrl.protocol == "https" && finalUrl.host.lowercase() in ALLOWED_HOSTS) { "Runtime download redirected to an untrusted host." }
            check(status == 200 || status == 206) { "Runtime download HTTP $status." }
            val append = offset > 0L && status == 206
            if (append) {
                val range = connection.getHeaderField("Content-Range") ?: ""
                check(range.startsWith("bytes $offset-")) { "Invalid HTTP Range response for runtime download." }
            }
            if (status == 200 && offset > 0L) temp.delete()
            val start = if (append) offset else 0L
            var received = start
            val context = currentCoroutineContext()
            connection.inputStream.use { input ->
                FileOutputStream(temp, append).buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        context.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count.toLong()
                        onProgress(RuntimeInstallProgress("Downloading Java 21 ARM64", received, EXPECTED_SIZE))
                    }
                    output.flush()
                }
            }
            if (temp.length() != EXPECTED_SIZE) {
                val actual = temp.length()
                temp.delete()
                error("Runtime archive size mismatch ($actual bytes). The partial file was discarded; retry the download.")
            }
            if (!sha256(temp).equals(EXPECTED_SHA256, true)) {
                temp.delete()
                error("Runtime archive SHA-256 mismatch. The invalid file was discarded; retry the download.")
            }
            check(temp.renameTo(archive)) { "Could not finalize the runtime archive." }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            connection.disconnect()
        }
    }

    private fun isValidArchive(file: File): Boolean =
        file.isFile && file.length() == EXPECTED_SIZE && runCatching { sha256(file).equals(EXPECTED_SHA256, true) }.getOrDefault(false)

    private fun extractTarXz(source: File, destination: File) {
        val rootPath = destination.canonicalPath + File.separator
        var totalWritten = 0L
        var entries = 0
        BufferedInputStream(FileInputStream(source)).use { buffered ->
            XZCompressorInputStream(buffered).use { xz ->
                TarArchiveInputStream(xz).use { tar ->
                    while (true) {
                        val entry: TarArchiveEntry = tar.nextTarEntry ?: break
                        entries++
                        check(entries <= MAX_ENTRIES) { "Runtime archive contains too many entries." }
                        val name = entry.name
                        check(name.isNotBlank() && !name.startsWith("/") && !name.split('/').any { it == ".." }) { "Unsafe path in runtime archive." }
                        val output = File(destination, name).canonicalFile
                        check(output.path.startsWith(rootPath)) { "Runtime archive path escapes its install directory." }
                        if (entry.isDirectory) {
                            check(output.mkdirs() || output.isDirectory) { "Could not create runtime directory." }
                        } else {
                            output.parentFile?.let { check(it.mkdirs() || it.isDirectory) { "Could not create runtime parent directory." } }
                            when {
                                entry.isSymbolicLink -> {
                                    val link = entry.linkName
                                    val resolved = if (File(link).isAbsolute) File(link).canonicalFile else File(output.parentFile, link).canonicalFile
                                    check(resolved.path == destination.canonicalPath || resolved.path.startsWith(rootPath)) { "Unsafe symbolic link in runtime archive." }
                                    Os.symlink(link, output.absolutePath)
                                }
                                entry.isLink -> {
                                    val linked = File(destination, entry.linkName).canonicalFile
                                    check(linked.path.startsWith(rootPath) && linked.isFile) { "Invalid hard link in runtime archive." }
                                    Os.link(linked.absolutePath, output.absolutePath)
                                }
                                entry.isFile -> {
                                    check(entry.size in 0..MAX_ENTRY_BYTES) { "Runtime archive entry is too large." }
                                    FileOutputStream(output).use { out ->
                                        val buffer = ByteArray(64 * 1024)
                                        while (true) {
                                            val count = tar.read(buffer)
                                            if (count < 0) break
                                            totalWritten += count
                                            check(totalWritten <= MAX_TOTAL_BYTES) { "Runtime archive expands beyond the safety limit." }
                                            out.write(buffer, 0, count)
                                        }
                                    }
                                    if ((entry.mode and 0b001001001) != 0) output.setExecutable(true, false)
                                }
                                else -> error("Unsupported special file in runtime archive: $name")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val JAVA_MAJOR = 21
        const val EXPECTED_SIZE = 28_675_516L
        const val EXPECTED_SHA256 = "8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe"
        private const val ARCHIVE_URL = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre21/jre21-android-arm64.tar.xz"
        private val ALLOWED_HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
        private const val MAX_ENTRIES = 50000
        private const val MAX_ENTRY_BYTES = 512L * 1024L * 1024L
        private const val MAX_TOTAL_BYTES = 1536L * 1024L * 1024L
    }
}
