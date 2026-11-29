package com.tbin.launcher

import android.content.Context
import android.os.Build
import java.io.File

/** Reports runtime, ARM64 native and bridge readiness without claiming that file presence proves gameplay. */
data class RuntimeReport(
    val supportedAbi: Boolean,
    val runtimeHome: File,
    val javaExecutable: File?,
    val jvmLibrary: File?,
    val androidNativeDirectory: File,
    val androidNativeLibraries: List<String>,
    val nativeBridgePresent: Boolean,
    val runtimeReady: Boolean,
    val engineReady: Boolean,
    val messages: List<String>
)

object AndroidRuntimeProbe {
    fun inspect(context: Context): RuntimeReport {
        val supported = Build.SUPPORTED_ABIS.contains("arm64-v8a")
        val home = File(context.filesDir, "runtime/Java-21")
        val java = File(home, "bin/java").takeIf { it.isFile && it.canExecute() }
        val jvm = listOf(
            File(home, "lib/server/libjvm.so"),
            File(home, "lib/aarch64/server/libjvm.so"),
            File(home, "jre/lib/aarch64/server/libjvm.so")
        ).firstOrNull { it.isFile }
        val nativeRoot = File(context.filesDir, "minecraft/natives")
        val nativeFiles = if (nativeRoot.isDirectory) nativeRoot.walkTopDown().filter { it.isFile && it.name.endsWith(".so") }.toList() else emptyList()
        val names = nativeFiles.map { it.name }.distinct().sorted()
        val bridge = File(context.applicationInfo.nativeLibraryDir, "libtbinjvm.so").isFile
        val runtimeReady = supported && java != null && jvm != null && File(home, "release").isFile
        val rendererReady = names.contains("liblwjgl.so") && names.contains("libglfw.so")
        val engineReady = runtimeReady && rendererReady && bridge
        val messages = buildList {
            add(if (supported) "Thiết bị hỗ trợ ABI ARM64." else "Thiết bị không có ABI arm64-v8a.")
            add(if (java != null) "Đã tìm thấy Java executable." else "Chưa có bin/java có quyền thực thi trong runtime/Java-21.")
            add(if (jvm != null) "Đã tìm thấy libjvm.so." else "Chưa tìm thấy libjvm.so trong runtime Java 21.")
            add("Số thư viện Android ARM64 đã giải nén: ${names.size}.")
            add(if (bridge) "Đã tìm thấy native JVM bridge." else "Native JVM bridge riêng của TBIN chưa được tích hợp.")
            add(if (rendererReady) "Đã tìm thấy LWJGL và GLFW native." else "Thiếu Android LWJGL/GLFW native bridge; Minecraft chưa thể render.")
            add("GLES3 test chỉ xác minh bề mặt đồ họa Android, không chứng minh Minecraft chạy được.")
        }
        return RuntimeReport(supported, home, java, jvm, nativeRoot, names, bridge, runtimeReady, engineReady, messages)
    }
}
