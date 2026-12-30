package id.zanqy.tetangga

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TransferSessionScreen(vm: TetanggaViewModel) {
    val s = vm.session ?: return
    val fraction = if (s.bytesTotal > 0) (s.bytesDone.toFloat() / s.bytesTotal).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(targetValue = fraction, animationSpec = tween(350, easing = LinearEasing), label = "p")
    val doneScale by animateFloatAsState(
        targetValue = if (s.done) 1f else 0.6f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 260f), label = "done"
    )
    val pulse = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha"
    )

    BackHandler {
        if (!s.done) {
            if (s.direction == "OUT") vm.cancelTransfer()
        } else vm.dismissSession()
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text("TETANGGA · TRANSFER", fontSize = 11.sp, letterSpacing = 2.sp,
                color = Color(0xCCFFFFFF), fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    s.done && s.failed -> if (s.direction == "OUT") "Gagal ke ${s.peerName}" else "Gagal dari ${s.peerName}"
                    s.direction == "OUT" -> if (s.done) "Terkirim ke ${s.peerName}" else "Mengirim ke ${s.peerName}"
                    else -> if (s.done) "Diterima dari ${s.peerName}" else "Menerima dari ${s.peerName}"
                },
                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                "${s.items.count { it.status == "Terkirim" || it.status == "Diterima" }} dari ${s.items.size} berkas · ${formatBytes(s.bytesDone)} / ${formatBytes(s.bytesTotal)}",
                fontSize = 12.sp, color = Palette.Muted
            )
        }
        Spacer(Modifier.height(18.dp))

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 14.dp.toPx()
                drawArc(
                    color = Color(0x33FFFFFF), startAngle = -90f, sweepAngle = 360f, useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = if (s.failed && s.done) Palette.Error else Color.White,
                    startAngle = -90f, sweepAngle = 360f * animated, useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            if (s.done) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(doneScale)) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape).background(if (s.failed) Color(0x33FF6B6B) else Palette.SuccessTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (s.failed) Icons.Filled.Close else Icons.Filled.Check,
                            contentDescription = null, tint = if (s.failed) Palette.Error else Palette.Success,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (s.failed) "Selesai dengan masalah" else "Selesai", fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send, contentDescription = null,
                        tint = Color.White.copy(alpha = pulseAlpha), modifier = Modifier.size(26.dp)
                    )
                    Text("%.0f%%".format(animated * 100), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(if (s.direction == "OUT") "mengirim…" else "menerima…", fontSize = 12.sp, color = Palette.Muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (!s.done) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text(
                    "${fmtSpeed(s.speedBps)} · sisa ${fmtEta(s.etaMs)}",
                    fontSize = 12.sp, color = Palette.Muted
                )
            }
        } else if (s.message != null) {
            Text(s.message ?: "", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(s.items) { _, it ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (it.status == "Mengirim" || it.status == "Menerima") Palette.SurfaceStrong else Palette.Surface
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape)
                                .background(
                                    when (it.status) {
                                        "Terkirim", "Diterima" -> Palette.SuccessTint
                                        "Gagal" -> Color(0x33FF6B6B)
                                        else -> Palette.PrimaryTint
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when (it.status) {
                                "Terkirim", "Diterima" -> Icon(
                                    Icons.Filled.Check, contentDescription = null,
                                    tint = Palette.Success, modifier = Modifier.size(16.dp)
                                )
                                "Gagal" -> Icon(
                                    Icons.Filled.Close, contentDescription = null,
                                    tint = Palette.Error, modifier = Modifier.size(16.dp)
                                )
                                "Mengirim", "Menerima" -> Icon(
                                    Icons.Filled.Refresh, contentDescription = null,
                                    tint = Color.White, modifier = Modifier.size(16.dp)
                                )
                                else -> Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0x99FFFFFF)))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.name, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (it.sizeBytes > 0) formatBytes(it.sizeBytes) else "—",
                                fontSize = 11.sp, color = Palette.Muted
                            )
                        }
                        Text(
                            when (it.status) {
                                "Menunggu" -> "menunggu"
                                "Mengirim" -> "mengirim"
                                "Menerima" -> "menerima"
                                "Terkirim" -> "terkirim"
                                "Diterima" -> "diterima"
                                else -> "gagal"
                            },
                            fontSize = 11.sp,
                            color = when (it.status) {
                                "Terkirim", "Diterima" -> Palette.Success
                                "Gagal" -> Palette.Error
                                "Mengirim", "Menerima" -> Color.White
                                else -> Palette.Muted
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!s.done) {
            LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
        }
        if (s.done) {
            Button(
                onClick = { vm.dismissSession() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Tutup") }
        } else if (s.direction == "OUT") {
            OutlinedButton(
                onClick = { vm.cancelTransfer() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Batalkan pengiriman", color = Palette.Error) }
        } else {
            Text("Menerima berkas…", fontSize = 12.sp, color = Palette.Muted)
        }
    }
    IncomingRequestDialog(vm)
    }
}
