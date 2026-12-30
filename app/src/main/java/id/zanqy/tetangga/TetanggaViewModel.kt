package id.zanqy.tetangga

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class TetanggaViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("tetangga_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    val deviceId: String
    var deviceName by mutableStateOf("")
        private set
    var wifiIp by mutableStateOf<String?>(null)
        private set
    var wifiOn by mutableStateOf(true)
        private set
    var peers = mutableStateListOf<Peer>()
        private set
    var history = mutableStateListOf<HistoryEntry>()
        private set
    var trustedIds = mutableStateListOf<String>()
        private set
    var pairedIds = mutableStateListOf<String>()
        private set
    var incoming by mutableStateOf<IncomingRequest?>(null)
        private set
    var receivingLabel by mutableStateOf<String?>(null)
        private set
    var transfer by mutableStateOf<TransferState?>(null)
        private set
    var flashState by mutableStateOf(FlashState())
        private set
    var flash: FlashModeManager? = null
        private set
    var directLink: DirectLinkManager? = null
        private set
    var directPeers = mutableStateListOf<DirectPeer>()
        private set
    var session by mutableStateOf<SessionState?>(null)
        private set
    var sessionVisible by mutableStateOf(false)
        private set
    private val recvBytes = HashMap<Int, Long>()
    private var recvBatchId: String = ""

    var snackbar by mutableStateOf<String?>(null)
        private set
    var pendingShare by mutableStateOf<PendingShare?>(null)

    private var discovery: LanDiscovery? = null
    private var server: LanServer? = null
    private var currentSender: LanSender? = null
    private val pendingRequests = ArrayList<Pair<IncomingRequest, (Boolean) -> Unit>>()

    init {
        deviceId = prefs.getString("deviceId", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("deviceId", it).apply()
        }
        deviceName = prefs.getString("deviceName", null) ?: android.os.Build.MODEL
        val historyType = object : TypeToken<List<HistoryEntry>>() {}.type
        runCatching {
            gson.fromJson<List<HistoryEntry>>(prefs.getString("history", "[]"), historyType)
        }.getOrNull()?.let { history.addAll(it) }
        val trustedType = object : TypeToken<List<String>>() {}.type
        runCatching {
            gson.fromJson<List<String>>(prefs.getString("trusted", "[]"), trustedType)
        }.getOrNull()?.let { trustedIds.addAll(it) }
        runCatching {
            gson.fromJson<List<String>>(prefs.getString("paired", "[]"), trustedType)
        }.getOrNull()?.let { pairedIds.addAll(it) }
    }

    fun start() {
        if (server != null) return
        flash = FlashModeManager(getApplication())
        directLink = DirectLinkManager(getApplication())
        refreshWifi()
        server = LanServer(
            context = getApplication(),
            onRequest = { req, decide ->
                viewModelScope.launch(Dispatchers.Main) {
                    pendingRequests.add(req to decide)
                    Log.d("TetanggaVM", "onRequest queued token=${req.token} size=${pendingRequests.size}")
                    if (incoming == null) showNextIncoming()
                }
            },
            isAutoAccept = { id -> trustedIds.contains(id) },
            onResult = { raw ->
                val entry = if (raw.direction == "Masuk" && raw.peerId == null) {
                    raw.copy(peerId = peers.firstOrNull { it.name == raw.peerName }?.id)
                } else raw
                viewModelScope.launch(Dispatchers.Main) {
                    receivingLabel = null
                    addHistory(entry)
                    snackbar = if (entry.status == "Diterima") {
                        "Diterima: ${entry.label}"
                    } else {
                        "Gagal menerima ${entry.label} (${entry.status})"
                    }
                    val ctx = getApplication<Application>()
                    notifyCompletion(
                        ctx,
                        if (entry.status == "Diterima") "Berkas diterima" else "Berkas gagal diterima",
                        "${entry.label} · ${entry.peerName}"
                    )
                }
            },
            onTransferProgress = { batchId, fromName, idx, kind, name, itemSize, received, batchTotal, batchBytes ->
                viewModelScope.launch(Dispatchers.Main) {
                    if (kind == "file") {
                        updateReceiveSession(batchId, fromName, idx, name, itemSize, received, batchTotal, batchBytes)
                    }
                }
            }
        ).also { it.start() }

        discovery = LanDiscovery(
            context = getApplication(),
            selfProvider = {
                Announce(
                    id = deviceId,
                    name = deviceName,
                    model = android.os.Build.MODEL,
                    port = server!!.port
                )
            },
            onPeer = { peer ->
                viewModelScope.launch(Dispatchers.Main) {
                    val idx = peers.indexOfFirst { it.id == peer.id }
                    if (idx >= 0) peers[idx] = peer else peers.add(peer)
                    peers.sortBy { it.name.lowercase() }
                }
            },
            onPrune = { expired ->
                viewModelScope.launch(Dispatchers.Main) {
                    peers.removeAll { expired.contains(it.id) }
                }
            }
        ).also { it.start() }
    }

    private fun showNextIncoming() {
        incoming = pendingRequests.firstOrNull()?.first
    }

    fun decideIncoming(accept: Boolean) {
        val current = incoming ?: run {
            Log.w("TetanggaVM", "decideIncoming called with incoming=null")
            return
        }
        val idx = pendingRequests.indexOfFirst { it.first.token == current.token }
        Log.d("TetanggaVM", "decideIncoming accept=$accept token=${current.token} idx=$idx size=${pendingRequests.size}")
        val decision = if (idx >= 0) pendingRequests.removeAt(idx).second else null
        incoming = null
        if (accept) receivingLabel = "Menerima ${current.fileName}…"
        decision?.invoke(accept)
        showNextIncoming()
    }

    fun startFlash() {
        val mgr = flash ?: return
        viewModelScope.launch(Dispatchers.Main) {
            flashState = FlashState(message = "Menyalakan Mode Kilat…")
            mgr.start { st ->
                viewModelScope.launch(Dispatchers.Main) {
                    flashState = st
                    refreshWifi()
                    discovery?.useInterface(if (st.active) getLocalIpv4() else null)
                    discovery?.announceNow()
                    if (st.active && st.ssid != null) {
                        directLink?.advertise(st.ssid, st.password ?: "", st.ownerIp ?: getLocalIpString(getApplication()) ?: "",
                            deviceName, st.band ?: "Langsung", st.bssid)
                    } else if (!st.active) directLink?.stop()
                    snackbar = st.message ?: if (st.active) "Mode Mandiri aktif (${st.band ?: "Wi-Fi langsung"})" else null
                }
            }
        }
    }

    fun stopFlash() {
        val mgr = flash ?: return
        viewModelScope.launch(Dispatchers.Main) {
            mgr.stop { st ->
                flashState = st
                refreshWifi()
                discovery?.useInterface(null)
                discovery?.announceNow()
                directLink?.stop()
                snackbar = "Mode Mandiri dimatikan"
            }
        }
    }

    fun scanDirect() {
        val link = directLink ?: return
        if (!link.hasBlePermissions()) {
            snackbar = "Izinkan Bluetooth/Lokasi untuk menemukan perangkat mandiri"
            return
        }
        directPeers.clear()
        link.scan { peer ->
            viewModelScope.launch(Dispatchers.Main) {
                if (directPeers.none { it.address == peer.address }) directPeers.add(peer)
            }
        }
    }

    fun joinDirect(peer: DirectPeer) {
        directLink?.joinDirect(peer) { ok, msg ->
            viewModelScope.launch(Dispatchers.Main) {
                snackbar = msg
                if (ok) {
                    refreshWifi()
                    discovery?.useInterface(getLocalIpv4())
                    discovery?.announceNow()
                }
            }
        }
    }

    private fun updateReceiveSession(
        batchId: String, fromName: String, idx: Int, name: String, itemSize: Long,
        received: Long, batchTotal: Int, batchBytes: Long
    ) {
        if (recvBatchId != batchId) {
            recvBatchId = batchId
            recvBytes.clear()
        }
        recvBytes[idx] = received
        val total = batchTotal.coerceAtLeast(1)
        val curIdx = idx.coerceIn(0, total - 1)
        val cur = session
        val items = if (cur != null && cur.direction == "IN" && cur.batchId == batchId) {
            cur.items.toMutableList()
        } else {
            MutableList(total) { i -> BatchItem("Berkas ${i + 1}", 0L, "Menunggu") }
        }
        while (items.size < total) items.add(BatchItem("Berkas ${items.size + 1}", 0L, "Menunggu"))
        items[curIdx] = BatchItem(name, itemSize, if (received >= itemSize && itemSize > 0) "Diterima" else "Menerima")
        val bytesDone = recvBytes.values.sum()
        val allDone = items.all { it.status == "Diterima" }
        session = SessionState(
            direction = "IN", peerName = fromName, batchId = batchId, items = items,
            bytesDone = bytesDone, bytesTotal = maxOf(batchBytes, items.sumOf { it.sizeBytes }),
            done = allDone,
            message = if (allDone) "${items.size} berkas diterima" else null
        )
        if (!sessionVisible) sessionVisible = true
    }

    fun dismissSession() {
        sessionVisible = false
        if (session?.done == true) session = null
    }

    fun dismissSnackbar() { snackbar = null }

    fun refresh() {
        refreshWifi()
        discovery?.announceNow()
    }

    private fun refreshWifi() {
        val ctx = getApplication<Application>()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = cm?.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        wifiOn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        wifiIp = getLocalIpString(ctx)
    }

    fun setName(raw: String): Boolean {
        val clean = raw.trim().take(32)
        if (clean.isEmpty()) return false
        deviceName = clean
        prefs.edit().putString("deviceName", clean).apply()
        discovery?.announceNow()
        return true
    }

    fun toggleTrusted(id: String) {
        if (trustedIds.contains(id)) trustedIds.remove(id) else trustedIds.add(id)
        prefs.edit().putString("trusted", gson.toJson(trustedIds)).apply()
        snackbar = if (trustedIds.contains(id)) "Terima otomatis aktif untuk perangkat ini"
        else "Terima otomatis dimatikan"
    }

    fun togglePaired(id: String) {
        val willPair = !pairedIds.contains(id)
        if (willPair) {
            pairedIds.add(id)
            if (!trustedIds.contains(id)) {
                trustedIds.add(id)
                prefs.edit().putString("trusted", gson.toJson(trustedIds)).apply()
            }
        } else pairedIds.remove(id)
        prefs.edit().putString("paired", gson.toJson(pairedIds)).apply()
        snackbar = if (willPair) "Perangkat ditandai • kirim & terima otomatis" else "Tanda perangkat dilepas"
    }

    fun pairedOnline(): List<Peer> = peers.filter { pairedIds.contains(it.id) }

    fun moveToTrash(id: String) {
        val idx = history.indexOfFirst { it.id == id }
        if (idx < 0) return
        history[idx] = history[idx].copy(trashed = true)
        saveHistory()
        snackbar = "Dipindahkan ke tong sampah"
    }

    fun restoreFromTrash(id: String) {
        val idx = history.indexOfFirst { it.id == id }
        if (idx < 0) return
        history[idx] = history[idx].copy(trashed = false)
        saveHistory()
        snackbar = "Berkas dipulihkan"
    }

    fun purgeFromTrash(id: String) {
        val idx = history.indexOfFirst { it.id == id && it.trashed }
        if (idx < 0) return
        history.removeAt(idx)
        saveHistory()
        snackbar = "Catatan dihapus (berkas di Downloads tidak dihapus)"
    }

    fun prepareShare(share: PendingShare) {
        pendingShare = share
    }

    fun clearShare() { pendingShare = null }

    @Suppress("UNCHECKED_CAST")
    fun sendFromShare(peerIds: List<String>, onDone: () -> Unit) {
        val share = pendingShare ?: return
        pendingShare = null
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val items = mutableListOf<SendItem>()
            if (share.text != null && share.uris.isEmpty()) {
                items.add(SendItem(null, share.text, "Pesan teks", "text/plain",
                    share.text.toByteArray(Charsets.UTF_8).size.toLong(), "text"))
            }
            for (uri in share.uris) {
                items.add(resolveUri(ctx, uri))
            }
            performSend(items, peerIds)
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun sendFiles(uris: List<Uri>, peerIds: List<String>) {
        if (uris.isEmpty() || peerIds.isEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val items = uris.map { resolveUri(ctx, it) }
            performSend(items, peerIds)
        }
    }

    fun sendText(text: String, peerIds: List<String>) {
        val clean = text.trim()
        if (clean.isEmpty() || peerIds.isEmpty()) return
        val bytes = clean.toByteArray(Charsets.UTF_8)
        viewModelScope.launch(Dispatchers.IO) {
            performSend(listOf(SendItem(null, clean, clean.take(60), "text/plain", bytes.size.toLong(), "text")), peerIds)
        }
    }

    fun cancelTransfer() {
        currentSender?.cancel()
    }

    private suspend fun performSend(items: List<SendItem>, peerIds: List<String>) {
        val ctx = getApplication<Application>()
        flash?.acquirePerfLocks()
        try {
        val targets = peers.filter { peerIds.contains(it.id) }
        if (targets.isEmpty()) {
            withContext(Dispatchers.Main) { snackbar = "Perangkat tujuan sudah tidak terhubung" }
            return
        }
        val total = items.size * targets.size
        val globalTotal = items.sumOf { it.sizeBytes } * targets.size.toLong().coerceAtLeast(1)
        val batchId = UUID.randomUUID().toString()
        val flatItems = ArrayList<BatchItem>(total)
        for (peer in targets) {
            for (item in items) {
                val label = if (item.kind == "text") item.text?.take(60) ?: "Pesan teks" else item.displayName
                flatItems.add(BatchItem(if (targets.size > 1) "$label → ${peer.name}" else label,
                    item.sizeBytes, "Menunggu"))
            }
        }
        val showSession = items.any { it.kind == "file" }
        withContext(Dispatchers.Main) {
            if (showSession) {
                session = SessionState(
                    direction = "OUT", peerName = targets.joinToString(", ") { it.name },
                    batchId = batchId, items = flatItems, bytesDone = 0L,
                    bytesTotal = globalTotal.coerceAtLeast(1L)
                )
                sessionVisible = true
            }
        }
        var globalDone = 0L
        var index = 0
        var okCount = 0
        var lastError = ""
        var lastTick = System.currentTimeMillis()
        var lastTickBytes = 0L
        for (peer in targets) {
            for (item in items) {
                index++
                val flatIdx = index - 1
                val sender = LanSender()
                currentSender = sender
                val itemStartGlobal = globalDone
                lastTick = System.currentTimeMillis()
                lastTickBytes = itemStartGlobal
                withContext(Dispatchers.Main) {
                    transfer = TransferState(item.displayName, index, total, 0L, item.sizeBytes, true,
                        itemStartGlobal, globalTotal.coerceAtLeast(1L))
                    if (showSession) session?.let { s ->
                        val list = s.items.toMutableList()
                        if (flatIdx in list.indices) list[flatIdx] = list[flatIdx].copy(status = "Mengirim")
                        session = s.copy(items = list, bytesDone = itemStartGlobal)
                    }
                }
                val result = sender.send(ctx, deviceId, deviceName, peer, item,
                    batchId, flatIdx, total, globalTotal.coerceAtLeast(1L)
                ) { sent, totalBytes ->
                    val now = System.currentTimeMillis()
                    val dt = ((now - lastTick) / 1000.0).coerceAtLeast(0.05)
                    val globalSent = itemStartGlobal + sent
                    val speed = ((globalSent - lastTickBytes) / dt).toLong().coerceAtLeast(0L)
                    val remain = globalTotal - globalSent
                    val eta = if (speed > 0 && remain > 0) (remain * 1000 / speed) else -1L
                    lastTick = now
                    lastTickBytes = globalSent
                    viewModelScope.launch(Dispatchers.Main) {
                        transfer = TransferState(
                            label = item.displayName, index = index, total = total,
                            sentBytes = sent, totalBytes = totalBytes, isSending = true,
                            globalSentBytes = globalSent, globalTotalBytes = globalTotal.coerceAtLeast(1L),
                            speedBps = speed, etaMs = eta,
                            waitingConfirm = sent >= totalBytes && totalBytes > 0
                        )
                        if (showSession) {
                            session = session?.copy(
                                bytesDone = globalSent, bytesTotal = globalTotal.coerceAtLeast(1L),
                                speedBps = speed, etaMs = eta
                            )
                        }
                    }
                }
                currentSender = null
                globalDone = itemStartGlobal + item.sizeBytes
                val label = if (item.kind == "text") item.text?.take(80) ?: "Pesan teks" else item.displayName
                addHistory(HistoryEntry(
                    direction = "Keluar", peerName = peer.name, peerId = peer.id, label = label,
                    sizeBytes = item.sizeBytes, kind = item.kind,
                    status = if (result.ok) "Terkirim" else result.message
                ))
                if (result.ok) okCount++ else lastError = "${peer.name}: ${result.message}"
                withContext(Dispatchers.Main) {
                    if (showSession) session?.let { s ->
                        val list = s.items.toMutableList()
                        if (flatIdx in list.indices) {
                            list[flatIdx] = list[flatIdx].copy(status = if (result.ok) "Terkirim" else "Gagal")
                        }
                        session = s.copy(items = list, bytesDone = if (result.ok) globalDone else itemStartGlobal,
                            done = index == total, failed = okCount < total,
                            message = if (index == total) {
                                if (okCount == total) "$okCount berkas terkirim"
                                else if (okCount > 0) "$okCount terkirim, ${total - okCount} gagal"
                                else "Gagal mengirim — $lastError"
                            } else null)
                    }
                }
            }
        }
        val summary = if (okCount == total) "Berhasil mengirim $okCount item"
        else if (okCount > 0) "$okCount berhasil, sebagian gagal — $lastError"
        else "Gagal mengirim — $lastError"
        notifyCompletion(ctx, if (okCount == total) "Kiriman selesai" else "Kiriman bermasalah", summary)
        withContext(Dispatchers.Main) {
            transfer = null
            snackbar = summary
        }
        } finally {
            if (!flashState.active) flash?.releasePerfLocks()
        }
    }

    fun notifyCompletion(ctx: Context, title: String, body: String) {
        try {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            val channelId = "tetangga_transfer"
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = android.app.NotificationChannel(channelId, "Status pengiriman",
                    android.app.NotificationManager.IMPORTANCE_DEFAULT)
                mgr.createNotificationChannel(ch)
            }
            val notification = androidx.core.app.NotificationCompat.Builder(ctx, channelId)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
                .build()
            mgr.notify(System.currentTimeMillis().toInt(), notification)
        } catch (e: Exception) {
            Log.w("TetanggaNotif", "notifyCompletion: ${e.message}")
        }
    }

    private fun saveHistory() {
        prefs.edit().putString("history", gson.toJson(history.toList())).apply()
    }

    private fun addHistory(entry: HistoryEntry) {
        history.add(0, entry)
        if (history.size > 200) history.removeAt(history.lastIndex)
        saveHistory()
    }

    private fun resolveUri(ctx: Context, uri: Uri): SendItem {
        var name = "berkas_${System.currentTimeMillis()}"
        var size = -1L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (e: Exception) {
            Log.w("Tetangga", "resolveUri: ${e.message}")
        }
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        if (size < 0) {
            size = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.available().toLong() } }.getOrNull() ?: 0L
            // available() bukan ukuran pasti untuk URI non-file; tetap kirim stream penuh,
            // tapi Content-Length harus tepat -> hitung dengan membaca sekali untuk URI kecil.
            if (uri.scheme == "content") {
                val exact = runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { inp ->
                        var count = 0L
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            count += n
                        }
                        count
                    }
                }.getOrNull()
                if (exact != null) size = exact
            }
        }
        return SendItem(uri, null, name, mime, size, "file")
    }

    override fun onCleared() {
        currentSender?.cancel()
        runCatching { flash?.stop({ }) }
        runCatching { directLink?.stop() }
        server?.stop()
        discovery?.stop()
        super.onCleared()
    }
}
