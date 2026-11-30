package com.tbin.launcher

import android.os.Bundle
import android.content.Intent
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

private val Bg = Color(0xFF101010)
private val Panel = Color(0xFF202020)
private val Crimson = Color(0xFFB5122B)
private val Muted = Color(0xFFAAAAAA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val catalog = MojangVersionCatalog()
        val profileStore = OfflineProfileStore(applicationContext)
        val installer = MinecraftInstaller(applicationContext)
        val runtimeManager = AndroidJavaRuntimeManager(applicationContext)
        val jvmLauncher = AndroidJvmProcessLauncher(File(applicationInfo.nativeLibraryDir))
        setContent {
            var versions by remember { mutableStateOf<List<GameVersion>>(emptyList()) }
            var selectedVersion by remember { mutableStateOf("") }
            var status by remember { mutableStateOf("Sẵn sàng") }
            var loading by remember { mutableStateOf(false) }
            var profiles by remember { mutableStateOf(profileStore.all()) }
            var activeProfile by remember { mutableStateOf(profileStore.selected()) }
            var profileDialog by remember { mutableStateOf(false) }
            var newUsername by remember { mutableStateOf("") }
            var profileError by remember { mutableStateOf<String?>(null) }
            var runtimeInstalling by remember { mutableStateOf(false) }
            var runtimeProgress by remember { mutableStateOf<RuntimeInstallProgress?>(null) }
            var runtimeMessage by remember { mutableStateOf("Java 21 ARM64 chưa được cài đặt.") }
            var jvmChecking by remember { mutableStateOf(false) }
            var jvmMessage by remember { mutableStateOf("JVM process chưa được kiểm tra trên thiết bị.") }
            var infoDialog by remember { mutableStateOf<String?>(null) }
            var settingsDialog by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                loading = true
                runCatching { catalog.load() }
                    .onSuccess {
                        versions = it
                        selectedVersion = it.firstOrNull { version ->
                            version.type == "release" && (version.id == "1.21" || version.id.startsWith("1.21."))
                        }?.id ?: ""
                        status = "Đã tải ${it.size} phiên bản từ Mojang"
                    }
                    .onFailure { status = "Không tải được danh sách: ${it.message}" }
                loading = false
            }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Bg, surface = Panel, primary = Crimson,
                onBackground = Color.White, onSurface = Color.White
            )) {
                Row(Modifier.fillMaxSize().background(Bg).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(2.1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                            Text("TBIN", color = Crimson, fontSize = 28.sp, fontWeight = FontWeight.Black)
                            Text(" Launcher", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                lifecycleScope.launch {
                                    loading = true
                                    runCatching { catalog.load(force = true) }
                                        .onSuccess {
                                            versions = it
                                            selectedVersion = it.firstOrNull { version ->
                                                version.type == "release" && (version.id == "1.21" || version.id.startsWith("1.21."))
                                            }?.id ?: selectedVersion
                                            status = "Đã cập nhật danh sách phiên bản"
                                        }
                                        .onFailure { status = "Lỗi mạng: ${it.message}" }
                                    loading = false
                                }
                            }, enabled = !loading) { Icon(Icons.Default.Refresh, "Refresh") }
                            IconButton(onClick = { settingsDialog = true }) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
                        }
                        MenuTile(Icons.Default.Info, "Giới thiệu TBIN-LAUNCHER", "Launcher Minecraft Java cho Android", onClick = { infoDialog = "TBIN Launcher\n\nLauncher Minecraft Java dành cho Android. Bản hiện tại đang hoàn thiện engine Android; chưa hỗ trợ khởi chạy thế giới Minecraft." })
                        MenuTile(Icons.Default.Gamepad, "Quản lý điều khiển", "Bố cục cảm ứng sẽ được cấu hình trong game", onClick = { infoDialog = "QUẢN LÝ ĐIỀU KHIỂN\n\nBố cục cảm ứng sẽ được bật sau khi tích hợp game surface và input bridge. Hiện tại chưa có cấu hình điều khiển trong game." })
                        MenuTile(Icons.Default.Folder, "Thư mục game", "Dữ liệu lưu trong bộ nhớ riêng ứng dụng", onClick = { infoDialog = "THƯ MỤC GAME\n\nĐường dẫn dữ liệu: ${filesDir.absolutePath}/minecraft\n\nKhông xóa dữ liệu người chơi tự động." })
                        MenuTile(Icons.Default.Download, "Tải dữ liệu Minecraft", status, onClick = { infoDialog = "TRẠNG THÁI TẢI\n\n$status" })
                        MenuTile(Icons.Default.Terminal, "Nhật ký", "Theo dõi tải xuống và quá trình khởi chạy", onClick = { infoDialog = "NHẬT KÝ\n\nTrạng thái: $status\n$runtimeMessage\n$jvmMessage" })
                        Button(
                            onClick = {
                                runtimeInstalling = true
                                runtimeProgress = null
                                runtimeMessage = "Đang tải và cài Java 21 ARM64…"
                                lifecycleScope.launch {
                                    runCatching {
                                        runtimeManager.installJava21Arm64 { progress ->
                                            this@MainActivity.runOnUiThread { runtimeProgress = progress }
                                        }
                                    }.onSuccess {
                                        runtimeMessage = "Java 21 ARM64 đã cài tại ${it.home.name}. Hãy chạy kiểm tra JVM trên thiết bị."
                                    }.onFailure {
                                        runtimeMessage = "Cài runtime thất bại: ${it.message}"
                                    }
                                    runtimeInstalling = false
                                }
                            },
                            enabled = !runtimeInstalling,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) { Text(if (runtimeInstalling) "INSTALLING JAVA 21…" else "INSTALL JAVA 21 ARM64") }
                        if (runtimeInstalling) {
                            LinearProgressIndicator(progress = { runtimeProgress?.fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
                        }
                        Text(runtimeMessage, color = Muted, fontSize = 10.sp, maxLines = 2)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    jvmChecking = true
                                    jvmMessage = "Đang kiểm tra java -version…"
                                    lifecycleScope.launch {
                                        runCatching {
                                            jvmLauncher.probeJava21(File(filesDir, "runtime/Java-21"), File(filesDir, "minecraft"))
                                        }.onSuccess { result ->
                                            jvmMessage = if (result.success) "JVM process OK: ${result.output.trim().take(100)}" else "JVM probe chưa đạt (exit=${result.exitCode}): ${result.output.trim().take(100)}"
                                        }.onFailure { jvmMessage = "JVM probe lỗi: ${it.message}" }
                                        jvmChecking = false
                                    }
                                },
                                enabled = !jvmChecking && !runtimeInstalling,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (jvmChecking) "CHECKING…" else "CHECK JVM", fontSize = 10.sp) }
                            OutlinedButton(
                                onClick = { startActivity(Intent(this@MainActivity, GraphicsTestActivity::class.java)) },
                                modifier = Modifier.weight(1f)
                            ) { Text("OPENGL TEST", fontSize = 10.sp) }
                        }
                        Text(jvmMessage, color = Muted, fontSize = 10.sp, maxLines = 2)
                        OutlinedButton(
                            onClick = { startActivity(Intent(this@MainActivity, DeviceDiagnosticsActivity::class.java)) },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        ) { Text("M7 DEVICE DIAGNOSTICS", fontSize = 11.sp, letterSpacing = 1.sp) }
                        OutlinedButton(onClick = { startActivity(Intent(this@MainActivity, LaunchReadinessActivity::class.java)) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("M8 LAUNCH READINESS", fontSize = 11.sp, letterSpacing = 1.sp) }
                        Spacer(Modifier.weight(1f))
                        Text("BUILD 0.6.1 • TOUCH UI FIX • ARM64", color = Muted, fontSize = 10.sp)
                    }
                    VerticalDivider(color = Color(0xFF303030), modifier = Modifier.fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.size(72.dp).background(Panel, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                            Text(activeProfile?.username?.take(1)?.uppercase() ?: "?", color = Crimson, fontSize = 34.sp, fontWeight = FontWeight.Black)
                        }
                        Text(activeProfile?.username ?: "Chưa có hồ sơ", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text("Tài khoản ngoại tuyến", color = Muted, fontSize = 12.sp)
                        TextButton(onClick = { profileDialog = true; profileError = null }) {
                            Icon(Icons.Default.ManageAccounts, null, tint = Crimson)
                            Spacer(Modifier.width(6.dp))
                            Text("Quản lý hồ sơ")
                        }
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Grass, null, tint = Crimson)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Phiên bản Minecraft", fontWeight = FontWeight.SemiBold)
                                Text(selectedVersion.ifBlank { "Đang tải danh sách phiên bản…" }, color = Muted, fontSize = 13.sp)
                            }
                        }
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("CHỌN PHIÊN BẢN")
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                versions.filter { v ->
                                    v.type == "snapshot" || (v.type == "release" && (v.id == "1.21" || v.id.startsWith("1.21.")))
                                }.forEach { v ->
                                    DropdownMenuItem(
                                        text = { Text("${v.id} • ${v.type}") },
                                        onClick = { selectedVersion = v.id; expanded = false }
                                    )
                                }
                            }
                        }
                        var installRunning by remember { mutableStateOf(false) }
                        var installProgress by remember { mutableStateOf<InstallProgress?>(null) }
                        Button(
                            onClick = {
                                installRunning = true
                                installProgress = null
                                status = "Đang chuẩn bị cài Minecraft $selectedVersion…"
                                lifecycleScope.launch {
                                    runCatching {
                                        installer.install(selectedVersion) { p -> installProgress = p }
                                    }.onSuccess {
                                        status = "Đã tải xong ${it.versionId}. Android native libs: ${it.nativeReport.extractedLibraries.size}. " + it.nativeReport.messages.joinToString(" ")
                                    }.onFailure {
                                        status = "Cài đặt lỗi: ${it.message}"
                                    }
                                    installRunning = false
                                }
                            },
                            enabled = !installRunning && selectedVersion.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                        ) { Text(if (installRunning) "DOWNLOADING…" else "DOWNLOAD GAME FILES", fontWeight = FontWeight.Black, letterSpacing = 1.sp) }
                        if (installRunning) {
                            LinearProgressIndicator(
                                progress = { installProgress?.fraction ?: 0f },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                            )
                            Text(
                                installProgress?.let { "${it.phase}: ${it.completed}/${it.total} • ${it.currentFile}" } ?: "Đang tải metadata Mojang…",
                                color = Muted,
                                fontSize = 10.sp
                            )
                        }
                        Text("PLAY sẽ mở khi Java Runtime và engine được tích hợp.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                        Text("Engine Minecraft chưa tích hợp", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }

            if (settingsDialog) {
                AlertDialog(
                    onDismissRequest = { settingsDialog = false },
                    title = { Text("CÀI ĐẶT TBIN LAUNCHER") },
                    text = { Text("Giao diện: Crimson / Dark\nKiến trúc ưu tiên: ARM64\nRuntime: Java 21 ARM64\nDữ liệu game: bộ nhớ riêng ứng dụng\n\nCác tùy chọn nâng cao sẽ được thêm khi engine Minecraft được tích hợp.", color = Muted) },
                    confirmButton = { TextButton(onClick = { settingsDialog = false }) { Text("ĐÓNG") } },
                    containerColor = Panel, titleContentColor = Color.White, textContentColor = Color.White
                )
            }
            infoDialog?.let { message ->
                AlertDialog(
                    onDismissRequest = { infoDialog = null },
                    title = { Text("TBIN LAUNCHER") },
                    text = { Text(message, color = Muted) },
                    confirmButton = { TextButton(onClick = { infoDialog = null }) { Text("ĐÓNG") } },
                    containerColor = Panel, titleContentColor = Color.White, textContentColor = Color.White
                )
            }
            if (profileDialog) {
                AlertDialog(
                    onDismissRequest = { profileDialog = false },
                    title = { Text("Hồ sơ ngoại tuyến") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Tạo nickname local để chơi đơn hoặc kiểm thử. Hồ sơ này không xác thực Microsoft, không cấp quyền sở hữu game và không dùng để vượt xác thực máy chủ online.", color = Muted, fontSize = 12.sp)
                            OutlinedTextField(
                                value = newUsername,
                                onValueChange = { newUsername = it; profileError = null },
                                label = { Text("Tên người chơi (3–16 ký tự)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            profileError?.let { Text(it, color = Color(0xFFFF7777), fontSize = 12.sp) }
                            Text("Hồ sơ trên thiết bị", fontWeight = FontWeight.Bold)
                            if (profiles.isEmpty()) Text("Chưa có hồ sơ nào.", color = Muted)
                            profiles.forEach { profile ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = activeProfile?.id == profile.id,
                                        onClick = {
                                            profileStore.select(profile.id)
                                            activeProfile = profile
                                        }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(profile.username, fontWeight = FontWeight.SemiBold)
                                        Text("UUID: ${profile.uuid.take(18)}…", color = Muted, fontSize = 9.sp)
                                    }
                                    IconButton(onClick = {
                                        runCatching { profileStore.delete(profile.id) }
                                            .onSuccess {
                                                profiles = profileStore.all()
                                                activeProfile = profileStore.selected()
                                            }
                                            .onFailure { profileError = it.message }
                                    }) { Icon(Icons.Default.Delete, "Xóa hồ sơ", tint = Color(0xFFFF7777)) }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            runCatching { profileStore.create(newUsername) }
                                .onSuccess {
                                    profiles = profileStore.all()
                                    activeProfile = it
                                    newUsername = ""
                                    profileError = null
                                }
                                .onFailure { profileError = it.message ?: "Không thể tạo hồ sơ." }
                        }) { Text("TẠO HỒ SƠ", color = Crimson) }
                    },
                    dismissButton = {
                        TextButton(onClick = { profileDialog = false }) { Text("ĐÓNG") }
                    },
                    containerColor = Panel,
                    titleContentColor = Color.White,
                    textContentColor = Color.White
                )
            }
        }
    }
}

@Composable
private fun MenuTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 9.dp).background(Panel, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Crimson, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
    }
}
