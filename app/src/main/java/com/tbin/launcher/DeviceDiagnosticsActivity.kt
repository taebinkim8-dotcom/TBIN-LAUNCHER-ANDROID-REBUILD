package com.tbin.launcher

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** M7: on-device diagnostics and user-controlled plain-text report export. */
class DeviceDiagnosticsActivity : Activity() {
    private lateinit var reportView: TextView
    private lateinit var statusView: TextView
    private var latestReport: String = ""
    private val screenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(12, 12, 14)
        window.navigationBarColor = Color.rgb(12, 12, 14)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LOW_PROFILE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 18, 22, 18)
            setBackgroundColor(Color.rgb(13, 13, 15))
        }
        val title = TextView(this).apply {
            text = "TBIN // M7 DEVICE DIAGNOSTICS"
            setTextColor(Color.rgb(224, 224, 228))
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
        }
        statusView = TextView(this).apply {
            text = "Preparing device report…"
            setTextColor(Color.rgb(180, 180, 188))
            textSize = 12f
            setPadding(0, 8, 0, 12)
        }
        reportView = TextView(this).apply {
            setTextColor(Color.rgb(220, 220, 224))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(14, 14, 14, 14)
            background = GradientDrawable().apply {
                setColor(Color.rgb(25, 25, 28))
                cornerRadius = 14f
                setStroke(1, Color.rgb(75, 75, 82))
            }
            text = "Waiting for first scan…"
        }
        val scroll = ScrollView(this).apply {
            addView(reportView)
            isFillViewport = true
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(makeButton("REFRESH SCAN") { scan() }, LinearLayout.LayoutParams(0, 48, 1f).apply { marginEnd = 8 })
        actions.addView(makeButton("EXPORT REPORT") { exportReport() }, LinearLayout.LayoutParams(0, 48, 1f).apply { marginEnd = 8 })
        actions.addView(makeButton("OPEN GLES TEST") {
            startActivity(Intent(this@DeviceDiagnosticsActivity, GraphicsTestActivity::class.java))
        }, LinearLayout.LayoutParams(0, 48, 1f))

        root.addView(title)
        root.addView(statusView)
        root.addView(actions)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 12 })
        setContentView(root)
        scan()
    }

    private fun makeButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 10f
        setTextColor(Color.WHITE)
        setOnClickListener { action() }
    }

    private fun scan() {
        statusView.text = "Scanning Android, ABI, runtime, process, memory, storage and input devices…"
        screenScope.launch {
            val result = withContext(Dispatchers.IO) { collectReport() }
            latestReport = result
            reportView.text = result
            statusView.text = "Scan complete • Export only shares the report after you choose a destination."
        }
    }

    private fun collectReport(): String {
        val runtime = runCatching { AndroidRuntimeProbe.inspect(applicationContext) }.getOrNull()
        val manager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        val stat = StatFs(filesDir.absolutePath)
        val freeBytes = stat.availableBytes
        val totalBytes = stat.totalBytes
        val inputNames: List<String> = buildList {
            for (id: Int in android.view.InputDevice.getDeviceIds()) {
                val device = android.view.InputDevice.getDevice(id) ?: continue
                val kinds = mutableListOf<String>()
                if ((device.sources and android.view.InputDevice.SOURCE_KEYBOARD) != 0) kinds.add("keyboard")
                if ((device.sources and android.view.InputDevice.SOURCE_MOUSE) != 0) kinds.add("mouse")
                if ((device.sources and android.view.InputDevice.SOURCE_TOUCHSCREEN) != 0) kinds.add("touchscreen")
                if ((device.sources and android.view.InputDevice.SOURCE_GAMEPAD) != 0) kinds.add("gamepad")
                add("${device.name} [${kinds.joinToString(", ").ifBlank { "other" }}]")
            }
        }
        val javaCheck = runtime?.javaExecutable?.let { executable -> probeJava(executable) } ?: "SKIPPED: Java executable missing or not executable"
        val glVersion = runCatching { manager.deviceConfigurationInfo?.glEsVersion }.getOrNull()
        return buildString {
            appendLine("TBIN LAUNCHER — M7 DEVICE DIAGNOSTICS")
            appendLine("Generated: ${java.time.Instant.now()}")
            appendLine("App: ${packageName} / 0.5.0 (5)")
            appendLine("----------------------------------------")
            appendLine("DEVICE")
            appendLine("Manufacturer: ${Build.MANUFACTURER}")
            appendLine("Model: ${Build.MODEL}")
            appendLine("Device: ${Build.DEVICE}")
            appendLine("Board / hardware: ${Build.BOARD} / ${Build.HARDWARE}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Locale: ${Locale.getDefault().toLanguageTag()}")
            appendLine("----------------------------------------")
            appendLine("MEMORY & STORAGE")
            appendLine("RAM total: ${formatBytes(memory.totalMem)}")
            appendLine("RAM available: ${formatBytes(memory.availMem)}")
            appendLine("Low-memory state: ${memory.lowMemory}")
            appendLine("App data volume free: ${formatBytes(freeBytes)} / ${formatBytes(totalBytes)}")
            appendLine("----------------------------------------")
            appendLine("JAVA RUNTIME")
            appendLine("Runtime home: ${runtime?.runtimeHome?.absolutePath ?: "probe failed"}")
            appendLine("Java executable: ${runtime?.javaExecutable?.absolutePath ?: "NOT FOUND"}")
            appendLine("JVM library: ${runtime?.jvmLibrary?.absolutePath ?: "NOT FOUND"}")
            appendLine("Runtime file checks: ${runtime?.runtimeReady ?: false}")
            appendLine("Java process probe: $javaCheck")
            appendLine("----------------------------------------")
            appendLine("ANDROID NATIVES / ENGINE")
            appendLine("Native directory: ${runtime?.androidNativeDirectory?.absolutePath ?: "unknown"}")
            appendLine("Native libraries: ${runtime?.androidNativeLibraries?.joinToString().orEmpty().ifBlank { "none" }}")
            appendLine("Native JVM bridge: ${runtime?.nativeBridgePresent ?: false}")
            appendLine("Engine readiness gate: ${runtime?.engineReady ?: false}")
            runtime?.messages?.forEach { appendLine("- $it") }
            appendLine("----------------------------------------")
            appendLine("INPUT DEVICES (${inputNames.size})")
            if (inputNames.isEmpty()) appendLine("No enumerated input devices") else inputNames.forEach { appendLine("- $it") }
            appendLine("----------------------------------------")
            appendLine("OPENGL")
            appendLine("System GLES feature string: ${glVersion ?: "not reported by package feature list"}")
            appendLine("Run OPEN GLES TEST for actual GL_VERSION / GL_RENDERER / GL_VENDOR values.")
            appendLine("----------------------------------------")
            appendLine("M7 LIMITATIONS")
            appendLine("This report is a diagnostic snapshot, not proof of Minecraft gameplay.")
            appendLine("The GLES activity is a surface smoke test; it is not the Minecraft LWJGL/GLFW renderer.")
            appendLine("No worlds are read, modified or deleted by this diagnostic scan.")
        }
    }

    private fun probeJava(executable: File): String = runCatching {
        val process = ProcessBuilder(executable.absolutePath, "-version").redirectErrorStream(true).start()
        val finished = process.waitFor(8, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            "TIMEOUT after 8 seconds"
        } else {
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim().take(500)
            "exit=${process.exitValue()} ${output.replace('\n', ' ')}"
        }
    }.getOrElse { "ERROR: ${it.javaClass.simpleName}: ${it.message}" }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = -1
        do { value /= 1024.0; index++ } while (value >= 1024 && index < units.lastIndex)
        return String.format(Locale.US, "%.2f %s", value, units[index])
    }

    override fun onDestroy() {
        screenScope.cancel()
        super.onDestroy()
    }

    private fun exportReport() {
        if (latestReport.isBlank()) {
            statusView.text = "Run a scan before exporting."
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "TBIN Launcher M7 Device Diagnostics")
            putExtra(Intent.EXTRA_TEXT, latestReport)
        }
        startActivity(Intent.createChooser(send, "Share M7 diagnostic report"))
    }
}
