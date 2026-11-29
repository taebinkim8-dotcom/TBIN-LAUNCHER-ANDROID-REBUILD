package com.tbin.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/** M8 launch preflight. It never fabricates readiness or starts an unsupported desktop JVM game. */
class LaunchReadinessActivity : Activity() {
    private lateinit var report: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(12, 12, 14)
        window.navigationBarColor = Color.rgb(12, 12, 14)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LOW_PROFILE
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22,18,22,18); setBackgroundColor(Color.rgb(13,13,15)) }
        val heading = TextView(this).apply { text = "TBIN // M8 LAUNCH READINESS"; textSize = 21f; setTextColor(Color.rgb(230,230,234)); typeface = Typeface.DEFAULT_BOLD }
        report = TextView(this).apply { textSize = 13f; typeface = Typeface.MONOSPACE; setTextColor(Color.rgb(220,220,224)); setPadding(14,14,14,14); text = "Checking prerequisites…" }
        val scroll = ScrollView(this).apply { addView(report) }
        val refresh = Button(this).apply { text = "RECHECK LAUNCH REQUIREMENTS"; setOnClickListener { refreshReport() } }
        root.addView(heading); root.addView(scroll, LinearLayout.LayoutParams(-1,0,1f)); root.addView(refresh)
        setContentView(root); refreshReport()
    }
    private fun refreshReport() {
        val runtime = runCatching { AndroidRuntimeProbe.inspect(applicationContext) }.getOrNull()
        val javaReady = runtime?.javaExecutable?.let { it.isFile && it.canExecute() } == true
        val jvmReady = runtime?.jvmLibrary?.isFile == true
        val nativeDir = runtime?.androidNativeDirectory
        val natives = runtime?.androidNativeLibraries.orEmpty()
        val bridgeReady = runtime?.nativeBridgePresent == true
        val engineReady = runtime?.engineReady == true
        val gameRoot = File(filesDir, "minecraft")
        val checks = listOf(
            "Java executable" to javaReady,
            "JVM shared library" to jvmReady,
            "Android native directory" to (nativeDir?.isDirectory == true),
            "Native libraries detected" to natives.isNotEmpty(),
            "Android LWJGL/GLFW bridge" to bridgeReady,
            "Engine readiness gate" to engineReady,
            "Minecraft versions directory" to File(gameRoot,"versions").isDirectory,
            "Minecraft libraries directory" to File(gameRoot,"libraries").isDirectory,
            "Minecraft assets directory" to File(gameRoot,"assets").isDirectory
        )
        val blocked = checks.filterNot { it.second }
        report.text = buildString {
            appendLine("M8 — MINECRAFT LAUNCH PREFLIGHT")
            appendLine("----------------------------------------")
            checks.forEach { (name,ok) -> appendLine("${if(ok) "[OK]" else "[MISSING]"} $name") }
            appendLine("----------------------------------------")
            appendLine("Java: ${runtime?.javaExecutable?.absolutePath ?: "not found"}")
            appendLine("JVM: ${runtime?.jvmLibrary?.absolutePath ?: "not found"}")
            appendLine("Android natives: ${natives.joinToString().ifBlank { "none" }}")
            appendLine("Game data root checked: ${gameRoot.absolutePath}")
            appendLine("----------------------------------------")
            if (blocked.isEmpty()) appendLine("PREFLIGHT PASSED — a physical-device launch test is still required.") else {
                appendLine("LAUNCH BLOCKED — ${blocked.size} requirement(s) missing")
                appendLine("Vanilla Mojang metadata does not include the custom Android GLFW/LWJGL bridge needed by Minecraft.")
                appendLine("The Java subprocess probe is not a Minecraft JVM bootstrapper.")
                appendLine("No PLAY action is exposed until the native bridge, game surface and input path are integrated.")
            }
            appendLine("----------------------------------------")
            appendLine("M8 status: launch preflight implemented; playable world not verified.")
        }
    }
}
