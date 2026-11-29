package com.tbin.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
        setContent {
            var versions by remember { mutableStateOf<List<GameVersion>>(emptyList()) }
            var selected by remember { mutableStateOf("1.21.1") }
            var status by remember { mutableStateOf("Sẵn sàng") }
            var loading by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                loading = true
                runCatching { catalog.load() }
                    .onSuccess { versions = it; status = "Đã tải ${it.size} phiên bản từ Mojang" }
                    .onFailure { status = "Không tải được danh sách: ${it.message}" }
                loading = false
            }
            LauncherScreen(
                versions = versions,
                selected = selected,
                status = status,
                loading = loading,
                onSelect = { selected = it },
                onRefresh = {
                    lifecycleScope.launch {
                        loading = true
                        runCatching { catalog.load(force = true) }
                            .onSuccess { versions = it; status = "Đã cập nhật danh sách phiên bản" }
                            .onFailure { status = "Lỗi mạng: ${it.message}" }
                        loading = false
                    }
                }
            )
        }
    }
}

@Composable
private fun LauncherScreen(
    versions: List<GameVersion>,
    selected: String,
    status: String,
    loading: Boolean,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Crimson,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Row(Modifier.fillMaxSize().background(Bg).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(2.1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                    Text("TBIN", color = Crimson, fontSize = 28.sp, fontWeight = FontWeight.Black)
                    Text("-LAUNCHER", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onRefresh, enabled = !loading) { Icon(Icons.Default.Refresh, "Refresh") }
                    Icon(Icons.Default.Settings, "Settings", tint = Color.White, modifier = Modifier.padding(10.dp))
                }
                MenuTile(Icons.Default.Info, "Giới thiệu TBIN-LAUNCHER", "Launcher Minecraft Java cho Android")
                MenuTile(Icons.Default.Gamepad, "Quản lý điều khiển", "Bố cục cảm ứng sẽ được cấu hình trong game")
                MenuTile(Icons.Default.Folder, "Thư mục game", "Lưu dữ liệu trong bộ nhớ riêng của ứng dụng")
                MenuTile(Icons.Default.Download, "Tải dữ liệu Minecraft", status)
                MenuTile(Icons.Default.Terminal, "Nhật ký", "Theo dõi tải xuống và quá trình khởi chạy")
                Spacer(Modifier.weight(1f))
                Text("BUILD 0.1.0 • ANDROID • ARM64 TARGET", color = Muted, fontSize = 10.sp)
            }
            VerticalDivider(color = Color(0xFF303030), modifier = Modifier.fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(12.dp))
                Box(Modifier.size(72.dp).background(Panel, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Person, null, tint = Crimson, modifier = Modifier.size(42.dp))
                }
                Text("Player", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Chế độ hồ sơ: chưa đăng nhập", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Grass, null, tint = Crimson)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Phiên bản Minecraft", fontWeight = FontWeight.SemiBold)
                        Text(selected, color = Muted, fontSize = 13.sp)
                    }
                    IconButton(onClick = onRefresh) { Icon(Icons.Default.Settings, "Version settings") }
                }
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("CHỌN PHIÊN BẢN")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        versions.take(80).forEach { v ->
                            DropdownMenuItem(
                                text = { Text("${v.id}  •  ${v.type}") },
                                onClick = { onSelect(v.id); expanded = false }
                            )
                        }
                    }
                }
                Button(
                    onClick = { /* Launch is intentionally disabled until runtime/auth/native engine is integrated. */ },
                    enabled = false,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson)
                ) { Text("PLAY", fontWeight = FontWeight.Black, letterSpacing = 2.sp) }
                Text("Chưa bật: cần tích hợp runtime và engine", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun MenuTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 9.dp).background(Panel, RoundedCornerShape(12.dp)).padding(14.dp),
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
