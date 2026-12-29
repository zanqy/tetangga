package id.zanqy.tetangga

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import com.google.gson.Gson
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

private const val TAG_DISC = "TetanggaDisc"
private const val DISC_PORT = 45876
private const val DISC_GROUP = "239.255.42.99"
private const val ANNOUNCE_MS = 2000L
const val PEER_TIMEOUT_MS = 7000L

fun getLocalIpv4(): InetAddress? {
    try {
        // Mode Kilat: antarmuka P2P / hotspot lebih diprioritaskan
        val ifaces0 = NetworkInterface.getNetworkInterfaces()
        while (ifaces0.hasMoreElements()) {
            val iface = ifaces0.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val name = iface.name
            if (!name.startsWith("p2p") && !name.startsWith("ap") && !name.contains("softap")) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) return addr
            }
        }
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback || iface.name.startsWith("dummy")) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                    if (iface.name.startsWith("wlan") || iface.name.startsWith("wi-fi")) return addr
                }
            }
        }
        val ifaces2 = NetworkInterface.getNetworkInterfaces()
        while (ifaces2.hasMoreElements()) {
            val iface = ifaces2.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) return addr
            }
        }
    } catch (e: Exception) {
        Log.w(TAG_DISC, "getLocalIpv4: ${e.message}")
    }
    return null
}

fun getLocalIpString(context: Context): String? {
    val fromNic = getLocalIpv4()?.hostAddress
    if (fromNic != null) return fromNic
    return try {
        val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val ip = wm?.connectionInfo?.ipAddress ?: 0
        if (ip == 0) null
        else "%d.%d.%d.%d".format(ip and 0xff, (ip shr 8) and 0xff, (ip shr 16) and 0xff, (ip shr 24) and 0xff)
    } catch (e: Exception) {
        null
    }
}

class LanDiscovery(
    private val context: Context,
    private val selfProvider: () -> Announce,
    private val onPeer: (Peer) -> Unit,
    private val onPrune: (Set<String>) -> Unit
) {
    private val gson = Gson()
    private val seen = ConcurrentHashMap<String, Peer>()
    @Volatile private var running = false
    private var rx: MulticastSocket? = null
    private var tx: DatagramSocket? = null
    private var lock: WifiManager.MulticastLock? = null

    fun start() {
        if (running) return
        running = true
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            lock = wm?.createMulticastLock("tetangga-discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG_DISC, "multicast lock gagal: ${e.message}")
        }
        try {
            val sock = MulticastSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISC_PORT))
            }
            rx = sock
            val iface = getLocalIpv4()?.let { runCatching { NetworkInterface.getByInetAddress(it) }.getOrNull() }
            if (iface != null) {
                try {
                    sock.joinGroup(InetSocketAddress(DISC_GROUP, DISC_PORT), iface)
                } catch (e: Exception) {
                    Log.w(TAG_DISC, "joinGroup gagal (broadcast tetap aktif): ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG_DISC, "buka socket discovery gagal: ${e.message}")
        }
        try {
            tx = DatagramSocket().apply { broadcast = true }
        } catch (e: Exception) {
            Log.e(TAG_DISC, "buka socket pengirim gagal: ${e.message}")
        }

        Thread({ receiveLoop() }, "tetangga-rx").start()
        Thread({ announceLoop() }, "tetangga-tx").start()
        Thread({ pruneLoop() }, "tetangga-prune").start()
        announceNow()
    }

    fun useInterface(addr: InetAddress?) {
        runCatching { tx?.close() }
        tx = try {
            if (addr != null) DatagramSocket(InetSocketAddress(addr, 0)).apply { broadcast = true }
            else DatagramSocket().apply { broadcast = true }
        } catch (e: Exception) {
            Log.w(TAG_DISC, "useInterface: ${e.message}")
            DatagramSocket().apply { broadcast = true }
        }
        announceNow()
    }

    fun announceNow() {
        val sock = tx ?: return
        val bytes = gson.toJson(selfProvider()).toByteArray(StandardCharsets.UTF_8)
        val targets = listOf(
            InetSocketAddress("255.255.255.255", DISC_PORT),
            InetSocketAddress(DISC_GROUP, DISC_PORT)
        )
        for (target in targets) {
            try {
                sock.send(DatagramPacket(bytes, bytes.size, target))
            } catch (e: Exception) {
                Log.d(TAG_DISC, "announce ke $target gagal: ${e.message}")
            }
        }
    }

    private fun receiveLoop() {
        val buf = ByteArray(2048)
        while (running) {
            val sock = rx ?: break
            try {
                val packet = DatagramPacket(buf, buf.size)
                sock.receive(packet)
                val raw = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                val a = gson.fromJson(raw, Announce::class.java) ?: continue
                if (a.v != 1 || a.id == selfProvider().id || a.port <= 0) continue
                val ip = packet.address.hostAddress ?: continue
                val peer = Peer(
                    id = a.id,
                    name = a.name.ifBlank { a.model },
                    model = a.model,
                    ip = ip,
                    port = a.port,
                    lastSeen = System.currentTimeMillis()
                )
                seen[peer.id] = peer
                onPeer(peer)
            } catch (e: SocketException) {
                if (!running) break
                Log.w(TAG_DISC, "receive: ${e.message}")
            } catch (e: Exception) {
                Log.d(TAG_DISC, "abaikan datagram: ${e.message}")
            }
        }
    }

    private fun announceLoop() {
        while (running) {
            announceNow()
            Thread.sleep(ANNOUNCE_MS)
        }
    }

    private fun pruneLoop() {
        while (running) {
            val now = System.currentTimeMillis()
            val active = seen.values.filter { now - it.lastSeen <= PEER_TIMEOUT_MS }.associateBy { it.id }
            val expired = seen.keys - active.keys
            if (expired.isNotEmpty()) {
                seen.keys.removeAll(expired)
                onPrune(expired)
            }
            Thread.sleep(1500L)
        }
    }

    fun stop() {
        running = false
        runCatching { rx?.close() }
        runCatching { tx?.close() }
        runCatching { lock?.release() }
        rx = null
        tx = null
        seen.clear()
    }
}
