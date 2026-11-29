package com.tbin.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun MinecraftInstallPanel(
    installer: MinecraftInstaller,
    versionId: String,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<InstallProgress?>(null) }
    var message by remember { mutableStateOf("Chưa cài phiên bản này") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("CÀI ĐẶT MINECRAFT", style = MaterialTheme.typography.titleMedium)
        Text("Phiên bản: $versionId", style = MaterialTheme.typography.bodySmall)
        if (running) {
            LinearProgressIndicator(
                progress = { progress?.fraction ?: 0f },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                progress?.let { "${it.phase}: ${it.completed}/${it.total} • ${it.currentFile}" }
                    ?: "Đang chuẩn bị metadata Mojang…",
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
        Button(
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                running = true
                progress = null
                message = "Đang tải metadata và kiểm tra cache…"
                scope.launch {
                    runCatching {
                        installer.install(versionId) { progress = it }
                    }.onSuccess {
                        message = "Đã tải xong client, ${it.libraryCount} thư viện và ${it.assetCount} assets. Runtime và engine vẫn cần được cài riêng."
                    }.onFailure {
                        message = "Cài đặt lỗi: ${it.message ?: "Lỗi không xác định"}"
                    }
                    running = false
                }
            }
        ) {
            Text(if (running) "ĐANG CÀI…" else "CÀI / KIỂM TRA FILE")
        }
    }
}
