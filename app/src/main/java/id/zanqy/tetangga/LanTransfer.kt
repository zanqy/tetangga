package id.zanqy.tetangga

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val TAG = "TetanggaNet"
private const val MAX_TEXT_BYTES = 1L * 1024 * 1024
private const val APPROVAL_TIMEOUT_S = 90L

private fun readHeaders(input: InputStream): Map<String, String> {
    val buffer = ByteArrayOutputStream()
    val one = ByteArray(1)
    var tail = 0
    while (buffer.size() < 16384) {
        val n = input.read(one)
        if (n < 0) break
        val byte = one[0].toInt() and 0xff
        buffer.write(byte)
        tail = ((tail shl 8) or byte) and 0xffffffff.toInt()
        if (tail == 0x0d0a0d0a) break
    }
    if (tail != 0x0d0a0d0a) return emptyMap()
    val text = buffer.toByteArray().toString(Charsets.ISO_8859_1)
    val lines = text.split("\r\n")
    val out = HashMap<String, String>()
    for (line in lines.drop(1)) {
        val idx = line.indexOf(':')
        if (idx > 0) {
            out[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
    }
    return out
}

private fun sendResponse(out: OutputStream, code: Int, reason: String) {
    val body = reason.toByteArray(StandardCharsets.UTF_8)
    val head = "HTTP/1.1 $code $reason\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
    out.write(head.toByteArray(StandardCharsets.US_ASCII))
    out.write(body)
    out.flush()
}

class LanServer(
    private val context: Context,
    private val onRequest: (IncomingRequest, (Boolean) -> Unit) -> Unit,
    private val isAutoAccept: (String) -> Boolean,
    private val onResult: (HistoryEntry) -> Unit,
    private val onTransferProgress: (
        batchId: String, fromName: String, batchIndex: Int, kind: String, name: String, itemSize: Long,
        received: Long, batchTotal: Int, batchBytes: Long
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> }
) {
    private val serverSocket = ServerSocket().apply {
        reuseAddress = true
        receiveBufferSize = 1 shl 20
        bind(InetSocketAddress("0.0.0.0", 0), 50)
    }
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false
    val port: Int = serverSocket.localPort

    fun start() {
        if (running) return
        running = true
        pool.execute {
            while (running) {
                try {
                    val client = serverSocket.accept()
                    pool.execute { handle(client) }
                } catch (e: Exception) {
                    if (!running) break
                    Log.w(TAG, "accept: ${e.message}")
                }
            }
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket.close() }
        pool.shutdownNow()
    }

    private fun handle(sock: Socket) {
        var ctxFrom = "Perangkat"
        var ctxName = "berkas"
        var ctxKind = "file"
        var ctxSize = -1L
        try {
            sock.soTimeout = 600_000
            runCatching { sock.receiveBufferSize = 1 shl 20 }
            runCatching { sock.sendBufferSize = 1 shl 20 }
            runCatching { sock.tcpNoDelay = true }
            val input = sock.getInputStream()
            val output = sock.getOutputStream()
            val headers = readHeaders(input)
            if (headers.isEmpty()) {
                sendResponse(output, 400, "Bad Request")
                return
            }
            val kind = headers["x-tetangga-kind"] ?: ""
            val fromId = headers["x-tetangga-id"] ?: ""
            val fromName = decode(headers["x-tetangga-name"] ?: "Perangkat")
            val fileName = decode(headers["x-tetangga-file-name"] ?: "berkas")
            val mime = decode(headers["x-tetangga-mime"] ?: "application/octet-stream")
            val size = headers["x-tetangga-file-size"]?.toLongOrNull() ?: -1L
            ctxFrom = fromName; ctxName = fileName; ctxKind = kind; ctxSize = size
            val transferToken = headers["x-tetangga-token"] ?: ""
            val batchId = headers["x-tetangga-batch-id"]?.takeIf { it.isNotBlank() } ?: transferToken
            val batchIndex = headers["x-tetangga-batch-index"]?.toIntOrNull() ?: 0
            val batchTotal = headers["x-tetangga-batch-total"]?.toIntOrNull() ?: 1
            val batchBytes = headers["x-tetangga-batch-bytes"]?.toLongOrNull() ?: size
            val progressPort = headers["x-tetangga-progress-port"]?.toIntOrNull() ?: 0
            val progressTarget = if (progressPort > 0 && transferToken.isNotEmpty()) {
                try { InetSocketAddress(sock.inetAddress, progressPort) } catch (_: Exception) { null }
            } else null
            val progressSock = if (progressTarget != null) runCatching { DatagramSocket() }.getOrNull() else null
            var lastProgressAt = 0L
            fun reportProgress(bytes: Long, force: Boolean = false) {
                val sockP = progressSock ?: return
                val target = progressTarget ?: return
                val now = System.currentTimeMillis()
                if (!force && now - lastProgressAt < 150L) return
                lastProgressAt = now
                val msg = "TETANGGA_PROGRESS|$transferToken|$bytes".toByteArray(StandardCharsets.UTF_8)
                runCatching { sockP.send(DatagramPacket(msg, msg.size, target)) }
            }
            var lastUiProgressAt = 0L
            fun <T : InputStream> tracked(src: T): InputStream = object : java.io.FilterInputStream(src) {
                var total = 0L
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len)
                    if (n > 0) {
                        total += n
                        reportProgress(total)
                        val now = System.currentTimeMillis()
                        if (now - lastUiProgressAt > 120L) {
                            lastUiProgressAt = now
                            onTransferProgress(batchId, fromName, batchIndex, kind, fileName, size, total, batchTotal, batchBytes)
                        }
                    }
                    return n
                }
                override fun read(): Int {
                    val n = super.read()
                    if (n >= 0) {
                        total += 1
                        reportProgress(total)
                        onTransferProgress(batchId, fromName, batchIndex, kind, fileName, size, total, batchTotal, batchBytes)
                    }
                    return n
                }
            }
            try {
            val fromIp = sock.inetAddress?.hostAddress ?: ""
            if (fromId.isEmpty() || (kind != "file" && kind != "text") || size < 0) {
                sendResponse(output, 400, "Header tidak lengkap")
                return
            }
            if (kind == "file" && size > 2L * 1024 * 1024 * 1024) {
                sendResponse(output, 413, "Berkas terlalu besar (maks 2 GB)")
                return
            }
            if (kind == "text" && size > MAX_TEXT_BYTES) {
                sendResponse(output, 413, "Teks terlalu panjang")
                return
            }

            Log.d(TAG, "handle start path=${headers[""] ?: ""} kind=$kind from=$fromId size=$size name=$fileName")
            val token = UUID.randomUUID().toString()
            val request = IncomingRequest(
                token = token,
                fromId = fromId,
                fromName = fromName,
                fromIp = fromIp,
                kind = kind,
                fileName = fileName,
                mime = mime,
                sizeBytes = size,
                text = null,
                batchId = batchId,
                batchIndex = batchIndex,
                batchTotal = batchTotal,
                batchBytes = batchBytes
            )
            val approved = if (isAutoAccept(fromId)) {
                true
            } else {
                val latch = CountDownLatch(1)
                var decision = false
                onRequest(request) { accept ->
                    decision = accept
                    latch.countDown()
                }
                val completed = latch.await(APPROVAL_TIMEOUT_S, TimeUnit.SECONDS)
                if (!completed || !decision) {
                    // Pastikan body permintaan terkuras agar TCP tidak mengirim RST
                    // yang bisa menggugurkan respons 403/408 di sisi pengirim.
                    runCatching { drain(input, size) }
                    sendResponse(output, if (completed) 403 else 408,
                        if (completed) "Ditolak penerima" else "Penerima tidak merespons")
                    onResult(HistoryEntry(
                        direction = "Masuk", peerName = fromName, label = fileName,
                        sizeBytes = size, kind = kind,
                        status = if (completed) "Ditolak" else "Gagal"
                    ))
                    return
                }
                true
            }
            if (!approved) {
                sendResponse(output, 403, "Ditolak penerima")
                return
            }
            Log.d(TAG, "disetujui kind=$kind name=$fileName size=$size")

            if (kind == "text") {
                val bytes = readFully(tracked(input), minOf(size, MAX_TEXT_BYTES))
                Log.d(TAG, "body terbaca ${bytes.size} byte")
                reportProgress(bytes.size.toLong(), force = true)
                onTransferProgress(batchId, fromName, batchIndex, kind, fileName, size, bytes.size.toLong(), batchTotal, batchBytes)
                val text = String(bytes, StandardCharsets.UTF_8)
                sendResponse(output, 200, "OK")
                Log.d(TAG, "respons 200 terkirim")
                onResult(HistoryEntry(
                    direction = "Masuk", peerName = fromName, peerId = null, label = text.take(80).ifBlank { "Pesan teks" },
                    sizeBytes = bytes.size.toLong(), kind = "text", status = "Diterima", text = text
                ))
            } else {
                val saved = saveToDownloads(context, fileName, mime) { out -> copyExact(tracked(input), out, size) }
                if (saved != null) {
                    reportProgress(size, force = true)
                    onTransferProgress(batchId, fromName, batchIndex, kind, fileName, size, size, batchTotal, batchBytes)
                    sendResponse(output, 200, "OK")
                    onResult(HistoryEntry(
                        direction = "Masuk", peerName = fromName, peerId = null, label = fileName,
                        sizeBytes = size, kind = "file", status = "Diterima", uri = saved.toString()
                    ))
                } else {
                    sendResponse(output, 500, "Gagal menyimpan berkas")
                    onResult(HistoryEntry(
                        direction = "Masuk", peerName = fromName, peerId = null, label = fileName,
                        sizeBytes = size, kind = "file", status = "Gagal"
                    ))
                }
            }
            } finally {
                runCatching { progressSock?.close() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "handle: ${e.message}")
            runCatching { sendResponse(sock.getOutputStream(), 500, "Transfer gagal") }
            if (ctxSize >= 0) {
                onResult(HistoryEntry(
                    direction = "Masuk", peerName = ctxFrom, label = ctxName,
                    sizeBytes = ctxSize, kind = ctxKind, status = "Gagal"
                ))
            }
        } finally {
            runCatching { sock.close() }
        }
    }
}

class LanSender {
    @Volatile private var cancelled = false
    private var connection: HttpURLConnection? = null
    private var progressSock: DatagramSocket? = null

    fun cancel() {
        cancelled = true
        connection?.disconnect()
        runCatching { progressSock?.close() }
    }

    fun send(
        context: Context,
        selfId: String,
        selfName: String,
        peer: Peer,
        item: SendItem,
        batchId: String,
        batchIndex: Int,
        batchTotal: Int,
        batchBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): SendResult {
        cancelled = false
        val token = UUID.randomUUID().toString()
        val confirmed = java.util.concurrent.atomic.AtomicLong(0L)
        val progressSockLocal = runCatching { DatagramSocket(0) }.getOrNull()
        progressSock = progressSockLocal
        val progressPort = progressSockLocal?.localPort ?: 0
        val listener = if (progressSockLocal != null) Thread({
            val buf = ByteArray(256)
            val pkt = DatagramPacket(buf, buf.size)
            while (!cancelled) {
                try {
                    progressSockLocal.receive(pkt)
                    val msg = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8)
                    val parts = msg.split("|")
                    if (parts.size == 3 && parts[0] == "TETANGGA_PROGRESS" && parts[1] == token) {
                        val bytes = parts[2].toLongOrNull() ?: continue
                        if (bytes > confirmed.get()) confirmed.set(bytes)
                    }
                } catch (_: Exception) {
                    if (cancelled || progressSockLocal.isClosed) break
                }
            }
        }, "tetangga-ack") else null
        listener?.start()
        val t0 = System.currentTimeMillis()
        val url = URL("http://${peer.ip}:${peer.port}/send")
        val conn = url.openConnection() as HttpURLConnection
        connection = conn
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 600_000
            conn.setRequestProperty("X-Tetangga-Id", selfId)
            conn.setRequestProperty("X-Tetangga-Name", enc(selfName))
            conn.setRequestProperty("X-Tetangga-Token", token)
            conn.setRequestProperty("X-Tetangga-Progress-Port", progressPort.toString())
            conn.setRequestProperty("X-Tetangga-Batch-Id", batchId)
            conn.setRequestProperty("X-Tetangga-Batch-Index", batchIndex.toString())
            conn.setRequestProperty("X-Tetangga-Batch-Total", batchTotal.toString())
            conn.setRequestProperty("X-Tetangga-Batch-Bytes", batchBytes.toString())
            conn.setRequestProperty("X-Tetangga-Kind", item.kind)
            conn.setRequestProperty("X-Tetangga-File-Name", enc(item.displayName))
            conn.setRequestProperty("X-Tetangga-Mime", enc(item.mime))
            conn.setRequestProperty("X-Tetangga-File-Size", item.sizeBytes.toString())
            conn.setFixedLengthStreamingMode(item.sizeBytes)
            conn.setRequestProperty("Content-Type", "application/octet-stream")

            val input: InputStream = if (item.kind == "text") {
                ByteArrayInputStream((item.text ?: "").toByteArray(StandardCharsets.UTF_8))
            } else {
                context.contentResolver.openInputStream(item.uri ?: return SendResult(false, "Berkas tidak ditemukan"))
                    ?: return SendResult(false, "Berkas tidak dapat dibaca")
            }
            val startedAt = System.currentTimeMillis()
            input.use { src ->
                conn.outputStream.use { dst ->
                    val buf = ByteArray(131072)
                    var written = 0L
                    var lastReport = 0L
                    while (!cancelled) {
                        val n = src.read(buf)
                        if (n < 0) break
                        dst.write(buf, 0, n)
                        written += n
                        val now = System.currentTimeMillis()
                        // Progres memakai konfirmasi byte dari penerima (UDP ACK) bila tersedia,
                        // bukan sekadar byte yang masuk buffer socket pengirim.
                        val ack = confirmed.get()
                        val visible = if (ack > 0) minOf(written, ack) else
                            if (now - startedAt > 1500) written else (written * 0.9).toLong()
                        if (now - lastReport > 120L || written == item.sizeBytes) {
                            onProgress(visible, item.sizeBytes)
                            lastReport = now
                        }
                    }
                    dst.flush()
                }
            }
            if (cancelled) return SendResult(false, "Dibatalkan")
            val code = conn.responseCode
            if (code == 200) onProgress(item.sizeBytes, item.sizeBytes)
            val message = when (code) {
                200 -> "Terkirim"
                403 -> "Ditolak penerima"
                408 -> "Penerima tidak merespons"
                413 -> "Berkas terlalu besar untuk penerima"
                else -> "Gagal (HTTP $code)"
            }
            SendResult(code == 200, message, System.currentTimeMillis() - t0)
        } catch (e: java.net.SocketTimeoutException) {
            SendResult(false, "Waktu habis / penerima tidak merespons", System.currentTimeMillis() - t0)
        } catch (e: java.net.ConnectException) {
            SendResult(false, "Perangkat tidak dapat dijangkau", System.currentTimeMillis() - t0)
        } catch (e: IOException) {
            SendResult(false, if (cancelled) "Dibatalkan" else "Koneksi terputus: ${e.message ?: "Wi-Fi bermasalah"}", System.currentTimeMillis() - t0)
        } catch (e: Exception) {
            SendResult(false, "Gagal mengirim: ${e.message ?: "error tidak diketahui"}", System.currentTimeMillis() - t0)
        } finally {
            conn.disconnect()
            connection = null
            runCatching { progressSockLocal?.close() }
            progressSock = null
        }
    }
}

data class SendResult(val ok: Boolean, val message: String, val elapsedMs: Long = 0L)

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
private fun decode(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

private fun readFully(input: InputStream, limit: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0L
    while (total < limit) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), limit - total).toInt())
        if (n < 0) break
        out.write(buf, 0, n)
        total += n
    }
    return out.toByteArray()
}

private fun drain(input: InputStream, size: Long) {
    val buf = ByteArray(65536)
    var remaining = size
    while (remaining > 0) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
        if (n < 0) break
        remaining -= n
    }
}

private fun copyExact(input: InputStream, output: OutputStream, size: Long) {
    val buf = ByteArray(65536)
    var remaining = size
    while (remaining > 0) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
        if (n < 0) throw IOException("Berkas terpotong (kurang $remaining byte)")
        output.write(buf, 0, n)
        remaining -= n
    }
    output.flush()
}

private fun safeName(name: String): String =
    name.substringAfterLast('/').replace(Regex("[^\\w.\\- ()]"), "_").ifBlank { "berkas" }

private fun saveToDownloads(
    context: Context,
    name: String,
    mime: String,
    write: (OutputStream) -> Unit
): Uri? {
    val safe = safeName(name)
    val type = mime.ifBlank { "application/octet-stream" }
    return if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safe)
            put(MediaStore.Downloads.MIME_TYPE, type)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return null
        try {
            val out = context.contentResolver.openOutputStream(uri) ?: run {
                runCatching {
                    context.contentResolver.update(uri, ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }, null, null)
                }
                return null
            }
            out.use { write(it) }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
            uri
        } catch (e: Exception) {
            Log.e(TAG, "simpan MediaStore gagal: ${e.message}")
            // Jangan biarkan berkas .pending tak terlihat; publikasikan hasil sebagian
            // (aturan perangkat: tidak pernah menghapus berkas).
            runCatching {
                context.contentResolver.update(uri, ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }, null, null)
            }
            null
        }
    } else {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists() && !dir.mkdirs()) return null
        val file = java.io.File(dir, safe)
        try {
            java.io.FileOutputStream(file).use { write(it) }
            androidx.core.content.FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
        } catch (e: Exception) {
            Log.e(TAG, "simpan Downloads gagal: ${e.message}")
            null
        }
    }
}
