package id.zanqy.tetangga

import java.util.UUID

data class Peer(
    val id: String,
    val name: String,
    val model: String,
    val ip: String,
    val port: Int,
    val lastSeen: Long = System.currentTimeMillis()
)

data class Announce(
    val v: Int = 1,
    val id: String,
    val name: String,
    val model: String,
    val port: Int,
    val ts: Long = System.currentTimeMillis()
)

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val direction: String,   // "Keluar" | "Masuk"
    val peerName: String,
    val peerId: String? = null,
    val label: String,
    val sizeBytes: Long = 0L,
    val kind: String,        // "file" | "text"
    val status: String,      // "Terkirim" | "Diterima" | "Ditolak" | "Gagal"
    val timeMs: Long = System.currentTimeMillis(),
    val uri: String? = null,
    val text: String? = null,
    val trashed: Boolean = false
)

data class IncomingRequest(
    val token: String,
    val fromId: String,
    val fromName: String,
    val fromIp: String,
    val kind: String,
    val fileName: String,
    val mime: String,
    val sizeBytes: Long,
    val text: String? = null,
    val batchId: String = "",
    val batchIndex: Int = 0,
    val batchTotal: Int = 1,
    val batchBytes: Long = 0L
)

data class BatchItem(
    val name: String,
    val sizeBytes: Long,
    val status: String = "Menunggu" // Menunggu | Mengirim | Menerima | Terkirim | Diterima | Gagal
)

data class SessionState(
    val direction: String,            // "OUT" (kirim) | "IN" (terima)
    val peerName: String,
    val batchId: String,
    val items: List<BatchItem>,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBps: Long = 0L,
    val etaMs: Long = -1L,
    val done: Boolean = false,
    val failed: Boolean = false,
    val message: String? = null
)

data class SendItem(
    val uri: android.net.Uri?,
    val text: String?,
    val displayName: String,
    val mime: String,
    val sizeBytes: Long,
    val kind: String
)

data class TransferState(
    val label: String,
    val index: Int,
    val total: Int,
    val sentBytes: Long,
    val totalBytes: Long,
    val isSending: Boolean,
    val globalSentBytes: Long = 0L,
    val globalTotalBytes: Long = 0L,
    val speedBps: Long = 0L,
    val etaMs: Long = -1L,
    val waitingConfirm: Boolean = false
)

data class PendingShare(
    val text: String? = null,
    val uris: List<android.net.Uri> = emptyList(),
    val label: String? = null
)

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}
