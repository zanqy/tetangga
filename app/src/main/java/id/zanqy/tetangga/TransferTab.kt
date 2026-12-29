package id.zanqy.tetangga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val transferFmt = SimpleDateFormat("HH:mm · dd MMM", Locale("id", "ID"))

private fun fmtEta(ms: Long): String = when {
    ms < 0 -> "menghitung…"
    ms < 1000 -> "< 1 dtk"
    ms < 60_000 -> "${ms / 1000} dtk"
    else -> "${ms / 60_000} mnt ${(ms % 60_000) / 1000} dtk"
}

private fun fmtSpeed(bps: Long): String = when {
    bps <= 0 -> "—"
    bps < 1_000_000 -> "%.0f KB/s".format(bps / 1000.0)
    else -> "%.2f MB/s".format(bps / 1_000_000.0)
}

@Composable
fun TransferTab(vm: TetanggaViewModel) {
    val tr = vm.transfer
    val outgoing = vm.history.filter { it.direction == "Keluar" && !it.trashed }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 12.dp, 16.dp, 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Status pengiriman", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Progres dikonfirmasi langsung dari penerima; notifikasi muncul saat selesai.",
                fontSize = 12.sp, color = Palette.Muted)
        }
        if (tr != null) {
            item {
                val pct = if (tr.globalTotalBytes > 0)
                    (tr.globalSentBytes.toFloat() / tr.globalTotalBytes).coerceIn(0f, 1f)
                else 0f
                Card(colors = CardDefaults.cardColors(containerColor = Palette.PrimaryTint)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Mengirim (${tr.index}/${tr.total})", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    color = Palette.PrimaryDark)
                                Text(tr.label, fontSize = 13.sp, color = Palette.OnSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("%.0f%%".format(pct * 100), fontWeight = FontWeight.Bold,
                                fontSize = 20.sp, color = Palette.PrimaryDark)
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${formatBytes(tr.globalSentBytes)} / ${formatBytes(tr.globalTotalBytes)}",
                                fontSize = 12.sp, color = Palette.Muted)
                            Text("${fmtSpeed(tr.speedBps)} · sisa ${fmtEta(tr.etaMs)}",
                                fontSize = 12.sp, color = Palette.Muted)
                        }
                        if (tr.waitingConfirm) {
                            Spacer(Modifier.height(4.dp))
                            Text("Menunggu konfirmasi penerima…", fontSize = 12.sp, color = Palette.Warning)
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { vm.cancelTransfer() }) {
                            Text("Batalkan", color = Palette.Error, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item {
            HorizontalDivider(color = Palette.Divider)
            Spacer(Modifier.height(4.dp))
            Text("Riwayat pengiriman", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
        if (outgoing.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Belum ada pengiriman", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Kirim file atau teks untuk melihat statusnya di sini.", fontSize = 12.sp, color = Palette.Muted)
                    }
                }
            }
        } else {
            items(outgoing, key = { it.id }) { e ->
                val ok = e.status == "Terkirim"
                Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .background(if (ok) Palette.SuccessTint else Color(0xFFFDECEA)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                contentDescription = null, tint = if (ok) Palette.Success else Palette.Error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Ke ${e.peerName} · ${formatBytes(e.sizeBytes)} · ${transferFmt.format(Date(e.timeMs))}",
                                fontSize = 11.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(e.status, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = if (ok) Palette.Success else Palette.Error,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
