package id.zanqy.tetangga

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

private const val TAG_DIRECT = "TetanggaDirect"

val DIRECT_SERVICE_UUID: UUID = UUID.fromString("0000f101-0000-1000-8000-00805f9b34fb")
val DIRECT_CHAR_UUID: UUID = UUID.fromString("aeaeff20-0000-1000-8000-00805f9b34fb")

data class DirectPeer(
    val address: String,
    val deviceName: String?,
    val ssid: String,
    val pass: String,
    val ip: String,
    val band: String,
    val bssid: String? = null
)

class DirectLinkManager(private val context: Context) {
    private val bt = (context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var advertiser: BluetoothLeAdvertiser? = null
    private var gattServer: BluetoothGattServer? = null
    private var scanner: BluetoothLeScanner? = null
    private var gattClient: BluetoothGatt? = null
    private var advCallback: AdvertiseCallback? = null
    private var scanCallback: ScanCallback? = null
    private var payload = ByteArray(0)
    private var networkRequest: NetworkRequest? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var advActive = false

    fun hasBlePermissions(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE)
        } else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        return perms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }

    fun advertise(ssid: String, pass: String, ip: String, deviceName: String, band: String, bssid: String? = null) {
        if (!hasBlePermissions() || bt == null || !bt.isEnabled) {
            Log.w(TAG_DIRECT, "BLE advertise dilewati (izin/BT mati)")
            return
        }
        val json = JSONObject().apply {
            put("s", ssid); put("p", pass); put("i", ip)
            put("n", deviceName); put("b", band)
            if (!bssid.isNullOrEmpty()) put("m", bssid)
        }.toString()
        payload = json.toByteArray(StandardCharsets.UTF_8)
        if (advActive) return
        advActive = true
        stopScanOnly()
        val mgr = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        runCatching { gattServer?.close() }
        gattServer = mgr?.openGattServer(context, object : BluetoothGattServerCallback() {
            override fun onCharacteristicReadRequest(
                device: BluetoothDevice?, requestId: Int, offset: Int,
                characteristic: BluetoothGattCharacteristic?
            ) {
                Log.d(TAG_DIRECT, "onCharacteristicReadRequest offset=$offset")
                val slice = if (offset >= payload.size) ByteArray(0)
                else payload.copyOfRange(offset, payload.size)
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
                }
            }
        })
        val service = BluetoothGattService(DIRECT_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val char = BluetoothGattCharacteristic(
            DIRECT_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        service.addCharacteristic(char)
        gattServer?.addService(service)

        advertiser = bt.bluetoothLeAdvertiser ?: return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(DIRECT_SERVICE_UUID))
            .setIncludeDeviceName(true)
            .build()
        advCallback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                Log.d(TAG_DIRECT, "BLE advertise aktif")
            }
            override fun onStartFailure(errorCode: Int) {
                Log.w(TAG_DIRECT, "BLE advertise gagal code=$errorCode")
            }
        }
        runCatching { advertiser?.startAdvertising(settings, data, advCallback) }
    }

    fun scan(onFound: (DirectPeer) -> Unit) {
        if (!hasBlePermissions() || bt == null || !bt.isEnabled) return
        stopScanOnly()
        scanner = bt.bluetoothLeScanner ?: return
        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val dev = result?.device ?: return
                connectAndRead(dev, onFound)
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(DIRECT_SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner?.startScan(listOf(filter), settings, scanCallback) }
    }

    private fun connectAndRead(device: BluetoothDevice, onFound: (DirectPeer) -> Unit) {
        if (gattClient != null) return
        gattClient = device.connectGatt(context, false, object : BluetoothGattCallback() {
            private var buffer = ByteArray(0)
            override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt?.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gattClient = null
                }
            }
            override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
                Log.d(TAG_DIRECT, "onServicesDiscovered status=$status count=${gatt?.services?.size ?: -1} uuids=${gatt?.services?.map { it.uuid }}")
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val svc = gatt?.services?.firstOrNull { it.uuid == DIRECT_SERVICE_UUID }
                val ch = svc?.characteristics?.firstOrNull { it.uuid == DIRECT_CHAR_UUID }
                if (ch == null) {
                    Log.w(TAG_DIRECT, "char $DIRECT_CHAR_UUID tidak ditemukan")
                    gatt?.disconnect(); gattClient = null
                    return
                }
                Log.d(TAG_DIRECT, "readCharacteristic ...")
                gatt?.readCharacteristic(ch)
            }
            override fun onCharacteristicRead(
                gatt: BluetoothGatt?, characteristic: BluetoothGattCharacteristic?, status: Int
            ) {
                val v = characteristic?.value
                if (v != null) handleRead(gatt, characteristic, v, status)
            }
            override fun onCharacteristicRead(
                gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic,
                value: ByteArray, status: Int
            ) {
                handleRead(gatt, characteristic, value, status)
            }
            private fun handleRead(
                gatt: BluetoothGatt?, characteristic: BluetoothGattCharacteristic?,
                value: ByteArray, status: Int
            ) {
                Log.d(TAG_DIRECT, "onCharacteristicRead status=$status len=${value.size}")
                if (status != BluetoothGatt.GATT_SUCCESS) return
                buffer += value
                val text = String(buffer, StandardCharsets.UTF_8)
                if (runCatching { JSONObject(text) }.isSuccess) {
                    val o = JSONObject(text)
                    onFound(DirectPeer(
                        address = gatt?.device?.address ?: device.address,
                        deviceName = gatt?.device?.name ?: device.name,
                        ssid = o.getString("s"), pass = o.getString("p"),
                        ip = o.getString("i"), band = o.optString("b", "Langsung"),
                        bssid = o.optString("m").takeIf { it.isNotEmpty() }
                    ))
                } else {
                    characteristic?.let { gatt?.readCharacteristic(it) }
                }
                gatt?.disconnect()
                gattClient = null
            }
        })
    }

    fun joinDirect(peer: DirectPeer, onResult: (Boolean, String) -> Unit) {
        // Memakai WifiManager.addNetwork dengan hiddenSSID=true agar bisa menyambung
        // ke AP tersembunyi (LocalOnlyHotspot / P2P GO) di semua API 24–36 tanpa dialog sistem.
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi == null) { onResult(false, "Wi-Fi tidak tersedia"); return }
        val conf = WifiConfiguration().apply {
            SSID = "\"${peer.ssid}\""
            if (peer.pass.isNotEmpty()) {
                preSharedKey = "\"${peer.pass}\""
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
            } else {
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
            }
            hiddenSSID = true
        }
        val id = runCatching { wifi.addNetwork(conf) }.getOrDefault(-1)
        if (id < 0) { onResult(false, "Gagal menambah jaringan langsung"); return }
        val ok = runCatching { wifi.enableNetwork(id, true) }.getOrDefault(false)
        onResult(ok, if (ok) "Menghubungkan ke ${peer.ssid}…"
                 else "Tidak bisa gabung otomatis; sambung manual dengan SSID & sandi di kartu Mode Mandiri")
    }

    private fun stopScanOnly() {
        val cb = scanCallback
        val sc = scanner
        if (cb != null && sc != null) runCatching { sc.stopScan(cb) }
        scanCallback = null
        runCatching { gattClient?.close() }
        gattClient = null
    }

    fun stop() {
        stopScanOnly()
        val acb = advCallback
        val adv = advertiser
        if (acb != null && adv != null) runCatching { adv.stopAdvertising(acb) }
        advCallback = null
        advActive = false
        runCatching { gattServer?.close() }
        gattServer = null
        networkCallback?.let { cb ->
            runCatching {
                context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
        networkRequest = null
    }
}
