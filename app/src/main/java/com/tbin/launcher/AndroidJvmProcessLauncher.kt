package com.tbin.launcher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

 data class JvmProbeResult(val success: Boolean, val exitCode: Int?, val output: String)

/** Android subprocess launcher for the Android-targeted JRE. Game start is gated on ARM64 renderer natives. */
class AndroidJvmProcessLauncher(private val nativeLibraryDirectory: File) {
    suspend fun probeJava21(runtimeHome: File, gameDirectory: File): JvmProbeResult = withContext(Dispatchers.IO) {
        val java = File(runtimeHome, "bin/java")
        check(java.isFile && java.canExecute()) { "Java 21 executable is missing or not executable." }
        val process = ProcessBuilder(java.absolutePath, "-version")
            .directory(gameDirectory)
            .redirectErrorStream(true)
            .apply { environment().putAll(environmentFor(runtimeHome, gameDirectory, File(gameDirectory, "cache"))) }
            .start()
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return@withContext JvmProbeResult(false, null, "Java version probe timed out after 20 seconds.")
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }.take(12000)
        JvmProbeResult(process.exitValue() == 0 && output.contains("21."), process.exitValue(), output)
    }

    fun launchMinecraft(
        runtimeHome: File,
        gameDirectory: File,
        plan: MinecraftLaunchPlan,
        nativeReport: AndroidNativeReport,
        maxHeapMb: Int
    ): Process {
        require(nativeReport.launchReady) { "Android ARM64 LWJGL/GLFW libraries are incomplete; Minecraft launch is blocked." }
        require(maxHeapMb in 512..8192) { "Invalid Java heap size." }
        val java = File(runtimeHome, "bin/java")
        require(java.isFile && java.canExecute()) { "Java 21 executable is not ready." }
        val nativeDir = File(gameDirectory, "natives/${plan.versionId}/arm64-v8a")
        val command = buildList {
            add(java.absolutePath)
            add("-Xms256M")
            add("-Xmx${maxHeapMb}M")
            add("-Djava.library.path=${nativeDir.absolutePath}:${nativeLibraryDirectory.absolutePath}")
            addAll(plan.jvmArguments.filterNot { it.startsWith("-Djava.library.path=") })
            add(plan.mainClass)
            addAll(plan.gameArguments)
        }
        return ProcessBuilder(command)
            .directory(plan.workingDirectory)
            .redirectErrorStream(true)
            .apply { environment().putAll(environmentFor(runtimeHome, gameDirectory, File(gameDirectory, "cache"), nativeDir)) }
            .start()
    }

    private fun environmentFor(runtimeHome: File, gameDirectory: File, cache: File, natives: File = File(gameDirectory, "natives")): Map<String, String> {
        cache.mkdirs()
        val libraryPaths = listOf(
            File(runtimeHome, "lib/aarch64"),
            File(runtimeHome, "lib"),
            natives,
            nativeLibraryDirectory,
            File("/system/lib64"),
            File("/vendor/lib64")
        ).filter { it.isDirectory }.joinToString(File.pathSeparator) { it.absolutePath }
        val oldPath = System.getenv("PATH").orEmpty()
        return mapOf(
            "JAVA_HOME" to runtimeHome.absolutePath,
            "HOME" to gameDirectory.absolutePath,
            "TMPDIR" to cache.absolutePath,
            "PATH" to (File(runtimeHome, "bin").absolutePath + File.pathSeparator + oldPath),
            "LD_LIBRARY_PATH" to libraryPaths,
            "POJAV_NATIVEDIR" to nativeLibraryDirectory.absolutePath
        )
    }
}
