package com.tbin.launcher

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Detects whether a compatible Android Java runtime has actually been provisioned.
 * This is deliberately a diagnostic gate, not a fake launcher: finding files alone
 * does not mean Minecraft can render or that the JVM is executable on this device.
 */
data class RuntimeReport(
    val supportedAbi: Boolean,
    val runtimeDirectory: File,
    val javaExecutable: File?,
    val jvmLibrary: File?,
    val lwjglDirectory: File?,
    val ready: Boolean,
    val messages: List<String>
)

object AndroidRuntimeProbe {
    fun inspect(context: Context): RuntimeReport {
        val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" }
        val root = File(context.filesDir, "runtime")
        val javaCandidates = listOf(
            File(root, "bin/java"),
            File(root, "jre/bin/java"),
            File(root, "jre/bin/java.so")
        )
        val java = javaCandidates.firstOrNull { it.isFile && it.canExecute() }
        val jvmCandidates = listOf(
            File(root, "lib/server/libjvm.so"),
            File(root, "lib/aarch64/server/libjvm.so"),
            File(root, "jre/lib/aarch64/server/libjvm.so"),
            File(root, "jre/lib/server/libjvm.so")
        )
        val jvm = jvmCandidates.firstOrNull { it.isFile }
        val lwjgl = File(root, "lwjgl")
        val nativeFiles = lwjgl.exists() && lwjgl.walkTopDown().any {
            it.isFile && it.name.endsWith(".so")
        }

        val messages = buildList {
            if (abi == null) add("Thiết bị không báo ABI arm64-v8a.")
            else add("ABI thiết bị: arm64-v8a.")
            if (java == null) add("Chưa tìm thấy Java executable có quyền chạy trong files/runtime.")
            else add("Đã tìm thấy Java executable.")
            if (jvm == null) add("Thiếu libjvm.so trong runtime.")
            else add("Đã tìm thấy libjvm.so.")
            if (!nativeFiles) add("Chưa có thư viện native LWJGL.")
            else add("Đã tìm thấy ít nhất một thư viện native LWJGL.")
            add("Kiểm tra file chưa chứng minh JVM khởi chạy được hoặc đồ họa Minecraft hoạt động.")
        }

        return RuntimeReport(
            supportedAbi = abi != null,
            runtimeDirectory = root,
            javaExecutable = java,
            jvmLibrary = jvm,
            lwjglDirectory = lwjgl.takeIf { nativeFiles },
            ready = abi != null && java != null && jvm != null && nativeFiles,
            messages = messages
        )
    }
}
