package id.zanqy.tetangga

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val fmt = SimpleDateFormat("HH:mm · dd MMM", Locale("id", "ID"))

private fun loadBitmap(ctx: android.content.Context, uriString: String?, maxPx: Int = 900): androidx.compose.ui.graphics.ImageBitmap? {
    if (uriString == null) return null
    return try {
        val stream = ctx.contentResolver.openInputStream(android.net.Uri.parse(uriString)) ?: return null
        stream.use { inp ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(inp, null, bounds)
            val scale = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / maxPx)
            val opts = BitmapFactory.Options().apply { inSampleSize = scale }
            ctx.contentResolver.openInputStream(android.net.Uri.parse(uriString))?.use { inp2 ->
                BitmapFactory.decodeStream(inp2, null, opts)?.asImageBitmap()
            }
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
fun RoomTab(vm: TetanggaViewModel) {
    val texts = vm.history.filter { it.kind == "text" && !it.trashed && (it.status == "Terkirim" || it.status == "Diterima") }
    val rooms: List<Pair<String, List<HistoryEntry>>> = remember(texts) {
        val grouped: Map<String, List<HistoryEntry>> = texts.groupBy { it.peerId ?: it.peerName }
        grouped.map { (key, list) -> key to list.sortedBy { it.timeMs } }
            .sortedByDescending { (_, list) -> list.last().timeMs }
    }
    var activeKey by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }

    if (activeKey != null) {
        val messages: List<HistoryEntry> = rooms.firstOrNull { it.first == activeKey }?.second ?: emptyList()
        val title = messages.firstOrNull()?.peerName ?: "Ruangan"
        val targetPeer = vm.peers.firstOrNull { (it.id ?: it.name) == activeKey }
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { activeKey = null }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Kembali")
                }
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(if (targetPeer != null) "Terhubung" else "Riwayat pesan", fontSize = 12.sp, color = Palette.Muted)
                }
                if (targetPeer != null && !vm.pairedIds.contains(targetPeer.id)) {
                    TextButton(onClick = { vm.togglePaired(targetPeer.id) }) { Text("Tandai", fontSize = 12.sp) }
                }
            }
            HorizontalDivider(color = Palette.Divider)
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp, 12.dp, 8.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { m ->
                    val mine = m.direction == "Keluar"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (mine) Palette.PrimaryTint else Palette.Surface
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(0.84f)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(m.text ?: m.label, fontSize = 14.sp, color = Palette.OnSurface)
                                Spacer(Modifier.height(4.dp))
                                Text(fmt.format(Date(m.timeMs)), fontSize = 10.sp, color = Palette.Muted)
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Palette.Divider)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it },
                    label = { Text("Tulis pesan…") }, modifier = Modifier.weight(1f), maxLines = 3
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = draft.isNotBlank() && targetPeer != null,
                    onClick = {
                        targetPeer?.let { vm.sendText(draft, listOf(it.id)) }
                        draft = ""
                    }
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim") }
            }
            if (targetPeer == null) {
                Text("Perangkat ini belum terhubung; pesan lama tetap bisa dibaca.",
                    fontSize = 11.sp, color = Palette.Warning, modifier = Modifier.padding(top = 4.dp))
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 12.dp, 16.dp, 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Ruangan teks", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Pesan teks yang dikirim & diterima, dikelompokkan per perangkat.",
                    fontSize = 12.sp, color = Palette.Muted)
            }
            if (rooms.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Email, contentDescription = null, tint = Palette.Primary, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("Belum ada ruangan", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("Kirim teks ke perangkat lain untuk memulai ruangan percakapan.",
                                fontSize = 13.sp, color = Palette.Muted)
                        }
                    }
                }
            } else {
                items(rooms, key = { it.first }) { (key, msgs) ->
                    Card(onClick = { activeKey = key }, colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(CircleShape).background(Palette.PrimaryTint),
                                contentAlignment = Alignment.Center
                            ) {
                                Text((msgs.last().peerName.take(1)).uppercase(), fontWeight = FontWeight.Bold,
                                    color = Palette.PrimaryDark, fontSize = 17.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(msgs.last().peerName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(msgs.last().text ?: msgs.last().label, fontSize = 13.sp, color = Palette.Muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(fmt.format(Date(msgs.last().timeMs)), fontSize = 10.sp, color = Palette.Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilesTab(vm: TetanggaViewModel, context: android.content.Context, onGoDevices: () -> Unit) {
    var showTrash by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<HistoryEntry?>(null) }
    var confirmTrash by remember { mutableStateOf<HistoryEntry?>(null) }
    var confirmPurge by remember { mutableStateOf<HistoryEntry?>(null) }
    var acknowledged by remember { mutableStateOf(false) }

    val received = vm.history.filter { it.direction == "Masuk" && it.status == "Diterima" && it.kind == "file" && !it.trashed }
    val trashed = vm.history.filter { it.trashed }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (showTrash) "Tong sampah" else "Berkas diterima", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (showTrash) "${trashed.size} item • validator hapus berlapis"
                     else "Ketuk berkas untuk melihat, tahan/hapus untuk memindahkan ke sampah",
                    fontSize = 12.sp, color = Palette.Muted)
            }
            OutlinedButton(onClick = { showTrash = !showTrash; acknowledged = false }) {
                Text(if (showTrash) "Kembali" else "Sampah (${trashed.size})", fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        val list = if (showTrash) trashed else received
        if (list.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(if (showTrash) "Tong sampah kosong" else "Belum ada berkas masuk",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(if (showTrash) "Berkas yang dihapus akan muncul di sini dan bisa dipulihkan."
                         else "Terima kiriman file dari perangkat lain; filenya bisa dilihat langsung di sini.",
                        fontSize = 13.sp, color = Palette.Muted)
                    if (!showTrash) {
                        Spacer(Modifier.height(10.dp))
                        TextButton(onClick = onGoDevices) { Text("Lihat perangkat") }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = Palette.Surface)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val thumb = remember(entry.uri) { loadBitmap(context, entry.uri, 160) }
                            if (thumb != null) {
                                Image(thumb, contentDescription = entry.label,
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop)
                            } else {
                                Box(
                                    Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Palette.PrimaryTint),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(entry.label.take(1).uppercase(), fontWeight = FontWeight.Bold,
                                        color = Palette.PrimaryDark, fontSize = 20.sp)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entry.peerName} · ${formatBytes(entry.sizeBytes)} · ${fmt.format(Date(entry.timeMs))}",
                                    fontSize = 11.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (!showTrash) {
                                        TextButton(onClick = { preview = entry }) { Text("Lihat", fontSize = 12.sp) }
                                        TextButton(onClick = { confirmTrash = entry }) {
                                            Text("Hapus", fontSize = 12.sp, color = Palette.Error)
                                        }
                                    } else {
                                        TextButton(onClick = { vm.restoreFromTrash(entry.id) }) { Text("Pulihkan", fontSize = 12.sp) }
                                        TextButton(onClick = { acknowledged = false; confirmPurge = entry }) {
                                            Text("Hapus permanen", fontSize = 12.sp, color = Palette.Error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    preview?.let { entry -> PreviewDialog(entry, context, onDismiss = { preview = null }) }

    confirmTrash?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmTrash = null },
            title = { Text("Pindahkan ke tong sampah?") },
            text = { Text("\"${entry.label}\" akan dipindahkan ke tong sampah dan masih bisa dipulihkan.") },
            confirmButton = {
                Button(onClick = { vm.moveToTrash(entry.id); confirmTrash = null }) { Text("Pindahkan") }
            },
            dismissButton = { TextButton(onClick = { confirmTrash = null }) { Text("Batal") } }
        )
    }

    confirmPurge?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmPurge = null },
            title = { Text("Konfirmasi hapus permanen") },
            text = {
                Column {
                    Text("Validator: ini menghapus catatan \"${entry.label}\" dari Tetangga. Berkas fisik di folder Downloads sengaja tidak dihapus untuk keamanan.")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it })
                        Text("Saya sudah yakin dan tidak ingin memulihkannya", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(enabled = acknowledged, onClick = {
                    vm.purgeFromTrash(entry.id); confirmPurge = null; acknowledged = false
                }) { Text("Hapus catatan") }
            },
            dismissButton = { TextButton(onClick = { confirmPurge = null; acknowledged = false }) { Text("Batal") } }
        )
    }
}

@Composable
private fun PreviewDialog(entry: HistoryEntry, context: android.content.Context, onDismiss: () -> Unit) {
    val uri = entry.uri?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() }
    val mime = uri?.let { runCatching { context.contentResolver.getType(it) }.getOrNull() } ?: ""
    val lower = entry.label.lowercase()
    val isVideo = mime.startsWith("video/") || lower.matches(Regex(".*\\.(mp4|mkv|webm|mov|3gp|avi)$"))
    val isAudio = mime.startsWith("audio/") || lower.matches(Regex(".*\\.(mp3|m4a|wav|ogg|aac|flac)$"))
    val isImage = mime.startsWith("image/") || lower.matches(Regex(".*\\.(jpg|jpeg|png|webp|gif|bmp)$"))

    val fullImage = remember(entry.uri, isImage) {
        if (isImage) loadBitmap(context, entry.uri, 1600) else null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                if ((isVideo || isAudio) && uri != null) {
                    AndroidView(
                        factory = { ctx ->
                            val player = ExoPlayer.Builder(ctx).build()
                            player.setMediaItem(MediaItem.fromUri(uri))
                            player.prepare()
                            player.playWhenReady = true
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = true
                                setShowFastForwardButton(true)
                                setShowRewindButton(true)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(if (isVideo) 300.dp else 140.dp),
                        onRelease = { view ->
                            view.player?.release()
                            view.player = null
                        }
                    )
                } else if (fullImage != null) {
                    Image(fullImage, contentDescription = entry.label,
                        modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Fit)
                } else if (entry.kind == "text" && entry.text != null) {
                    Text(entry.text, fontSize = 14.sp, maxLines = 12, overflow = TextOverflow.Ellipsis)
                } else {
                    Text("${entry.peerName} · ${formatBytes(entry.sizeBytes)}\n${fmt.format(Date(entry.timeMs))}",
                        fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            if (entry.uri != null) {
                Button(onClick = {
                    openReceivedFile(context, entry.uri)
                    onDismiss()
                }) { Text("Buka di aplikasi lain") }
            } else TextButton(onClick = onDismiss) { Text("Tutup") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}
