package id.zanqy.tetangga

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DevicesTab(
    vm: TetanggaViewModel,
    onPickFilesFor: (String) -> Unit,
    onSendTextFor: (String) -> Unit,
    onStartFlash: () -> Unit,
    onStopFlash: () -> Unit
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            if (!vm.wifiOn) {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.WarningTint)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = Palette.Warning)
                            Spacer(Modifier.width(8.dp))
                            Text("Wi-Fi belum aktif", fontWeight = FontWeight.SemiBold, color = Palette.Warning)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Tetangga bekerja lewat Wi-Fi yang sama. Aktifkan Wi-Fi lalu tekan Coba lagi.",
                            fontSize = 13.sp, color = Palette.OnSurface)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                            }) { Text("Buka Wi-Fi") }
                            TextButton(onClick = { vm.refresh() }) { Text("Coba lagi") }
                        }
                    }
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.PrimaryTint)) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Wi-Fi · ${vm.wifiIp ?: "menghubungkan…"}",
                                fontWeight = FontWeight.SemiBold, color = Palette.PrimaryDark, fontSize = 14.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (vm.peers.isEmpty()) "Mencari perangkat tetangga…"
                                else "${vm.peers.size} perangkat ditemukan di jaringan ini",
                                fontSize = 13.sp, color = Palette.Muted
                            )
                        }
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Segarkan", tint = Palette.Primary)
                        }
                    }
                }
            }
        }

        item {
            val f = vm.flashState
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (f.active) Palette.SuccessTint else Palette.Surface
                )
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Mode Mandiri", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                color = if (f.active) Palette.Success else Palette.OnSurface)
                            Text(
                                if (f.active) "${f.mode ?: "Hotspot"} · ${f.band ?: "Wi-Fi"}"
                                else "Hotspot / Wi-Fi Direct langsung — tanpa Wi-Fi ketiga & tanpa internet",
                                fontSize = 12.sp, color = Palette.Muted
                            )
                        }
                        FilledTonalButton(
                            onClick = if (f.active) onStopFlash else onStartFlash,
                            enabled = f.message != "Menyalakan Mode Kilat…"
                        ) {
                            Text(if (f.active) "Matikan" else "Aktifkan", maxLines = 1)
                        }
                    }
                    if (f.active) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = Palette.Divider)
                        Spacer(Modifier.height(8.dp))
                        val info = "SSID: ${f.ssid ?: "-"}\nSandi: ${f.password ?: "(tanpa sandi)"}"
                        Text(info, fontSize = 13.sp, color = Palette.OnSurface)
                        Spacer(Modifier.height(4.dp))
                        Text("Perangkat lain bisa menemukan otomatis lewat Bluetooth lalu tekan Gabung, atau sambung manual ke Wi-Fi ini. IP: ${f.ownerIp ?: "-"}",
                            fontSize = 12.sp, color = Palette.Muted)
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Tetangga Mode Kilat", info))
                            android.widget.Toast.makeText(context, "Info hotspot disalin", android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text("Salin info hotspot", fontSize = 12.sp) }
                    } else if (f.message != null && f.message != "Menyalakan Mode Kilat…") {
                        Spacer(Modifier.height(6.dp))
                        Text(f.message, fontSize = 12.sp, color = Palette.Error)
                    }
                }
            }
        }

        item {
            if (!vm.flashState.active) {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Gabung ke perangkat mandiri", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text("Cari HP lain yang menyalakan Mode Mandiri lewat Bluetooth.",
                                    fontSize = 12.sp, color = Palette.Muted)
                            }
                            FilledTonalButton(onClick = { vm.scanDirect() }) {
                                Text("Cari", maxLines = 1)
                            }
                        }
                        vm.directPeers.forEach { peer ->
                            HorizontalDivider(color = Palette.Divider)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(peer.deviceName ?: peer.ssid, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                    Text("${peer.band} · ${peer.ssid}", fontSize = 11.sp, color = Palette.Muted)
                                }
                                Button(onClick = { vm.joinDirect(peer) }) { Text("Gabung", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }

        if (vm.peers.isEmpty() && vm.wifiOn) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(64.dp).clip(CircleShape).background(Palette.PrimaryTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null, tint = Palette.Primary, modifier = Modifier.size(32.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Belum ada perangkat tetangga", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Buka Tetangga di HP atau tablet lain yang terhubung ke Wi-Fi yang sama. Perangkat akan muncul otomatis.",
                            fontSize = 13.sp, color = Palette.Muted
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { vm.refresh() }) { Text("Segarkan") }
                    }
                }
            }
        } else if (vm.peers.isNotEmpty()) {
            item {
                Text("Perangkat terdekat", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = Palette.OnSurface, modifier = Modifier.padding(top = 4.dp))
            }
            items(vm.peers.toList(), key = { it.id }) { peer ->
                PeerCard(
                    peer = peer,
                    paired = vm.pairedIds.contains(peer.id),
                    trusted = vm.trustedIds.contains(peer.id),
                    onTogglePaired = { vm.togglePaired(peer.id) },
                    onToggleTrusted = { vm.toggleTrusted(peer.id) },
                    onFile = { onPickFilesFor(peer.id) },
                    onText = { onSendTextFor(peer.id) }
                )
            }
        }
    }
}

@Composable
private fun PeerCard(
    peer: Peer,
    paired: Boolean,
    trusted: Boolean,
    onTogglePaired: () -> Unit,
    onToggleTrusted: () -> Unit,
    onFile: () -> Unit,
    onText: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (paired) Palette.PrimaryTint else Palette.Surface
        ),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Palette.Surface),
                    contentAlignment = Alignment.Center
                ) {
                    Text(peer.name.take(1).uppercase(), fontWeight = FontWeight.Bold,
                        color = Palette.PrimaryDark, fontSize = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(peer.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (paired) {
                            Spacer(Modifier.width(6.dp))
                            Text("• Ditandai", fontSize = 11.sp, color = Palette.PrimaryDark,
                                fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text("${peer.model} · ${peer.ip}", fontSize = 12.sp, color = Palette.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onToggleTrusted) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = if (trusted) "Matikan terima otomatis" else "Aktifkan terima otomatis",
                        tint = if (trusted) Color(0xFFC77700) else Palette.Muted
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onFile, modifier = Modifier.weight(1f)) {
                    Text("Kirim file", maxLines = 1)
                }
                OutlinedButton(onClick = onText, modifier = Modifier.weight(1f)) {
                    Text("Kirim teks", maxLines = 1)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = paired, onCheckedChange = { onTogglePaired() }, modifier = Modifier.size(36.dp))
                Text("Tandai perangkat ini (kirim langsung & selalu terima)",
                    fontSize = 12.sp, color = Palette.Muted)
            }
        }
    }
}

@Composable
fun HistoryTab(vm: TetanggaViewModel, context: android.content.Context, onGoDevices: () -> Unit) {
    val fmt = remember { SimpleDateFormat("HH:mm · dd MMM", Locale("id", "ID")) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 16.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (vm.history.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = Palette.Primary, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Belum ada riwayat", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("Kiriman yang berhasil, ditolak, atau gagal akan tercatat di sini.",
                            fontSize = 13.sp, color = Palette.Muted)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onGoDevices) { Text("Lihat perangkat") }
                    }
                }
            }
        } else {
            items(vm.history.toList(), key = { it.id }) { entry ->
                val isIn = entry.direction == "Masuk"
                val ok = entry.status == "Terkirim" || entry.status == "Diterima"
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape)
                                    .background(if (isIn) Palette.SuccessTint else Palette.PrimaryTint),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (isIn) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    tint = if (isIn) Palette.Success else Palette.Primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (isIn) "Dari ${entry.peerName}" else "Ke ${entry.peerName}",
                                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(entry.label, fontSize = 13.sp, color = Palette.Muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(entry.status, fontSize = 11.sp,
                                color = if (ok) Palette.Success else Palette.Error,
                                fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${fmt.format(Date(entry.timeMs))}" +
                                    (if (entry.sizeBytes > 0) " · ${formatBytes(entry.sizeBytes)}" else ""),
                                fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.weight(1f)
                            )
                            if (isIn && entry.status == "Diterima") {
                                if (entry.kind == "file" && entry.uri != null) {
                                    TextButton(onClick = { openReceivedFile(context, entry.uri) }) {
                                        Text("Buka berkas", fontSize = 12.sp)
                                    }
                                } else if (entry.kind == "text" && entry.text != null) {
                                    TextButton(onClick = {
                                        copyText(context, entry.text)
                                    }) { Text("Salin teks", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(
    vm: TetanggaViewModel,
    nameDraft: String,
    onNameDraft: (String) -> Unit
) {
    val invalid = nameDraft.isBlank()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 16.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Nama perangkat", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Ini yang terlihat oleh perangkat lain di Wi-Fi yang sama.",
                        fontSize = 12.sp, color = Palette.Muted)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = nameDraft, onValueChange = onNameDraft,
                        label = { Text("Nama") }, singleLine = true,
                        isError = invalid,
                        supportingText = if (invalid) ({ Text("Nama tidak boleh kosong", color = Palette.Error) }) else null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        enabled = !invalid && nameDraft.trim() != vm.deviceName,
                        onClick = { vm.setName(nameDraft) }
                    ) { Text("Simpan nama") }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Terima otomatis", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Default: setiap kiriman harus disetujui. Tekan bintang di kartu perangkat untuk mempercayainya.",
                        fontSize = 12.sp, color = Palette.Muted)
                    if (vm.trustedIds.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = Palette.Divider)
                        Spacer(Modifier.height(8.dp))
                        vm.trustedIds.forEach { id ->
                            val peer = vm.peers.firstOrNull { it.id == id }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFC77700), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(peer?.name ?: "Perangkat tepercaya (${id.take(8)}…)",
                                    fontSize = 13.sp, modifier = Modifier.weight(1f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                TextButton(onClick = { vm.toggleTrusted(id) }) { Text("Batalkan", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Tentang Tetangga", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Versi 1.0 · Berbagi file, foto, dan teks langsung antar perangkat pada satu Wi-Fi. Tanpa akun, tanpa cloud, tanpa internet.",
                        fontSize = 13.sp, color = Palette.Muted)
                    Spacer(Modifier.height(6.dp))
                    Text("IP perangkat ini: ${vm.wifiIp ?: "tidak terdeteksi"}",
                        fontSize = 12.sp, color = Palette.Muted)
                }
            }
        }
    }
}

private fun copyText(context: android.content.Context, text: String) {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Tetangga", text))
    android.widget.Toast.makeText(context, "Teks disalin", android.widget.Toast.LENGTH_SHORT).show()
}
