package id.zanqy.tetangga

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG_FLASH = "TetanggaFlash"

data class FlashState(
    val active: Boolean = false,
    val ssid: String? = null,
    val password: String? = null,
    val band: String? = null,
    val ownerIp: String? = null,
    val mode: String? = null,
    val bssid: String? = null,
    val message: String? = null
)

class FlashModeManager(private val context: Context) {
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val p2p = context.applicationContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val power = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private var channel: WifiP2pManager.Channel? = null
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var receiver: BroadcastReceiver? = null
    private val starting = AtomicBoolean(false)

    @Volatile var state = FlashState()
        private set

    fun acquirePerfLocks() {
        if (wifiLock == null) {
            wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tetangga-transfer")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wakeLock == null) {
            wakeLock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tetangga:transfer")?.apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L)
            }
        }
    }

    fun releasePerfLocks() {
        runCatching { wifiLock?.release() }
        runCatching { wakeLock?.release() }
        wifiLock = null
        wakeLock = null
    }

    fun start(onState: (FlashState) -> Unit) {
        if (state.active || !starting.compareAndSet(false, true)) return
        acquirePerfLocks()
        val ctx = context.applicationContext
        if (Build.VERSION.SDK_INT >= 29) {
            tryP2p(onState, use5G = true) { ok ->
                if (!ok) tryP2p(onState, use5G = false) { ok2 ->
                    if (!ok2) tryLocalHotspot(onState)
                }
            }
        } else {
            // WifiP2pConfig.Builder baru ada di API 29; Android 7–9 langsung ke LocalOnlyHotspot
            tryLocalHotspot(onState)
        }
    }

    private fun tryP2p(onState: (FlashState) -> Unit, use5G: Boolean, onFail: (Boolean) -> Unit) {
        val mgr = p2p
        if (mgr == null) {
            onFail(false)
            return
        }
        try {
            channel = mgr.initialize(context.applicationContext, context.mainLooper, null)
            registerConnectionReceiver(onState)
            val builder = WifiP2pConfig.Builder()
            builder.setNetworkName("DIRECT-Tt")
            builder.setPassphrase("tetangga12345678")
            if (use5G && Build.VERSION.SDK_INT >= 29) {
                builder.setGroupOperatingBand(android.net.wifi.SoftApConfiguration.BAND_5GHZ)
            }
            val ch = channel ?: run { onFail(false); return }
            mgr.createGroup(ch, builder.build(), object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.d(TAG_FLASH, "createGroup sukses 5G=$use5G")
                    starting.set(false)
                    val guess = FlashState(
                        active = true, ssid = "DIRECT-Tt", password = "tetangga12345678",
                        band = if (use5G) "5 GHz (diminta)" else "2,4 GHz",
                        ownerIp = getHotspotIp() ?: "192.168.49.1", mode = "Wi-Fi Direct"
                    )
                    state = guess
                    onState(guess)
                }
                override fun onFailure(reason: Int) {
                    Log.w(TAG_FLASH, "createGroup gagal 5G=$use5G reason=$reason")
                    onFail(false)
                }
            })
        } catch (e: Exception) {
            Log.w(TAG_FLASH, "tryP2p: ${e.message}")
            onFail(false)
        }
    }

    private fun registerConnectionReceiver(onState: (FlashState) -> Unit) {
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action != WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) return
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_INFO, WifiP2pInfo::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_INFO) as? WifiP2pInfo
                }
                val group = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_GROUP, WifiP2pGroup::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_GROUP) as? WifiP2pGroup
                }
                if (group != null && group.isGroupOwner) {
                    val freq = runCatching { wifi?.connectionInfo?.frequency ?: 0 }.getOrDefault(0)
                    val band = if (freq >= 4900) "5 GHz" else "2,4 GHz"
                    val ownerIp = info?.groupOwnerAddress?.hostAddress
                        ?: getHotspotIp() ?: "192.168.49.1"
                    state = FlashState(
                        active = true,
                        ssid = group.networkName?.trim('"'),
                        password = group.passphrase,
                        band = band,
                        ownerIp = ownerIp,
                        bssid = runCatching { wifi?.connectionInfo?.bssid }.getOrNull(),
                        mode = "Wi-Fi Direct"
                    )
                    starting.set(false)
                    onState(state)
                }
            }
        }
        receiver = rcv
        context.applicationContext.registerReceiver(
            rcv, IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        )
    }

    private fun tryLocalHotspot(onState: (FlashState) -> Unit) {
        if (Build.VERSION.SDK_INT < 26 || wifi == null) {
            starting.set(false)
            state = FlashState(message = "Perangkat tidak mendukung hotspot/Wi-Fi Direct")
            onState(state)
            return
        }
        try {
            wifi.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = res
                    val cfg = if (Build.VERSION.SDK_INT >= 30) res.softApConfiguration else null
                    val ssid = cfg?.ssid ?: "Tetangga-Flash"
                    val pwd = if (Build.VERSION.SDK_INT >= 30) cfg?.passphrase else null
                    val band = "Hotspot lokal"
                    state = FlashState(
                        active = true, ssid = ssid, password = pwd, band = band,
                        ownerIp = getHotspotIp(), mode = "Hotspot lokal",
                        bssid = runCatching { wifi?.connectionInfo?.bssid }.getOrNull()
                    )
                    starting.set(false)
                    onState(state)
                }
                override fun onFailed(reason: Int) {
                    starting.set(false)
                    state = FlashState(message = "Gagal menyalakan hotspot (kode $reason). Cek izin Lokasi/Wi-Fi.")
                    onState(state)
                }
                override fun onStopped() {
                    if (state.active) {
                        state = FlashState()
                        onState(state)
                    }
                }
            }, null)
        } catch (e: Exception) {
            starting.set(false)
            state = FlashState(message = "Tidak bisa mulai hotspot: ${e.message}")
            onState(state)
        }
    }

    fun stop(onState: (FlashState) -> Unit) {
        receiver?.let { runCatching { context.applicationContext.unregisterReceiver(it) } }
        receiver = null
        p2p?.removeGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {}
            override fun onFailure(reason: Int) {}
        })
        runCatching { reservation?.close() }
        reservation = null
        releasePerfLocks()
        state = FlashState()
        onState(state)
    }

    companion object {
        fun getHotspotIp(): String? {
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name
                    if (!name.startsWith("p2p") && !name.startsWith("ap") && !name.contains("softap")) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val a = addrs.nextElement()
                        if (a is Inet4Address && !a.isLoopbackAddress) return a.hostAddress
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG_FLASH, "getHotspotIp: ${e.message}")
            }
            return null
        }
    }
}
