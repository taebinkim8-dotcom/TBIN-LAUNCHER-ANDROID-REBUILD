package com.tbin.launcher

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipFile

 data class AndroidNativeReport(
    val classifierCount: Int,
    val extractedLibraries: List<String>,
    val launchReady: Boolean,
    val messages: List<String>
)

object AndroidNativeInstaller {
    private val supportedClassifiers = listOf("natives-android-arm64", "natives-android-aarch64", "tbin-android-arm64")
    private val requiredForLwjgl = setOf("liblwjgl.so", "libglfw.so")

    fun findAndroidArm64Classifier(library: JSONObject): JSONObject? {
        val classifiers = library.optJSONObject("downloads")?.optJSONObject("classifiers") ?: return null
        return supportedClassifiers.firstNotNullOfOrNull { name -> classifiers.optJSONObject(name) }
    }

    fun extract(versionId: String, archives: List<File>, gameRoot: File): AndroidNativeReport {
        val target = File(gameRoot, "natives/$versionId/arm64-v8a")
        val staging = File(gameRoot, "natives/$versionId/arm64-v8a.staging")
        staging.deleteRecursively()
        staging.mkdirs()
        val extracted = linkedSetOf<String>()
        var totalBytes = 0L
        try {
            archives.forEach { archive ->
                check(archive.isFile) { "Native archive is missing: ${archive.name}" }
                ZipFile(archive).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.endsWith(".so", true)) continue
                        check(!entry.name.startsWith("/") && !entry.name.split('/').any { it == ".." }) { "Unsafe path in Android native archive." }
                        val name = entry.name.substringAfterLast('/')
                        if (name.isBlank() || name in extracted) continue
                        check(entry.size in 1..MAX_LIBRARY_BYTES) { "Native library has an invalid or excessive size." }
                        val output = File(staging, name)
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(output).use { out ->
                                val buffer = ByteArray(32 * 1024)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    totalBytes += count
                                    check(totalBytes <= MAX_TOTAL_BYTES) { "Android native bundle exceeds the extraction limit." }
                                    out.write(buffer, 0, count)
                                }
                            }
                        }
                        check(isAarch64Elf(output)) { "Rejected non-ARM64 ELF library: $name" }
                        output.setReadable(true, true)
                        output.setExecutable(true, true)
                        extracted += name
                    }
                }
            }
            if (extracted.isNotEmpty()) {
                target.deleteRecursively()
                check(staging.renameTo(target)) { "Could not activate extracted Android native libraries." }
            } else {
                staging.deleteRecursively()
            }
        } catch (failure: Throwable) {
            staging.deleteRecursively()
            throw failure
        }
        val missing = requiredForLwjgl - extracted
        val messages = buildList {
            if (archives.isEmpty()) add("Mojang metadata did not provide an Android ARM64 native classifier. Linux x86_64 natives are intentionally not used on Android.")
            if (extracted.isNotEmpty()) add("Extracted ${extracted.size} AArch64 ELF libraries from Android-specific classifiers.")
            if (missing.isNotEmpty()) add("Missing graphics bridge libraries: ${missing.joinToString()}. The Minecraft renderer cannot start yet.")
            add("ARM64 ELF validation does not by itself prove Android linker or renderer compatibility.")
        }
        return AndroidNativeReport(archives.size, extracted.toList(), missing.isEmpty(), messages)
    }

    private fun isAarch64Elf(file: File): Boolean {
        val header = ByteArray(20)
        FileInputStream(file).use { input -> if (input.read(header) != header.size) return false }
        if (header[0] != 0x7f.toByte() || header[1] != 'E'.code.toByte() || header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()) return false
        if (header[4].toInt() != 2 || header[5].toInt() != 1) return false
        val machine = ((header[19].toInt() and 0xff) shl 8) or (header[18].toInt() and 0xff)
        return machine == 183
    }

    private const val MAX_LIBRARY_BYTES = 128L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 384L * 1024L * 1024L
}
