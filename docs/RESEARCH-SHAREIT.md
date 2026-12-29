# Riset: cara kerja "Ultra Fast Mode" SHAREit (v6.55.28_AP)

Bukan reverse engineering untuk meniru kode/asset secara langsung — hanya untuk memahami arsitektur jaringan agar bisa mengimplementasikan "Mode Kilat" di Tetangga secara independen.

## Artifact yang dibongkar
- Sumber: APKPure CMS API (`com.lenovo.anyshare.gps`), diunduh via `download.pureapk.com`.
- `com.lenovo.anyshare.gps` `versionCode=4765528` `versionName=6.55.28_AP`, 85.390.754 byte, SHA-256 `af421b9350c9d449c01c7b9a9bd881317a1807133c5f79e041d764b994dc3054`.
- Tanda tangan: `CN=LenovoApp, OU=Research, O=Lenovo` (`bd102a946698...`). 12 `classes*.dex`.
- Alat: `aapt`, `apktool d`, `strings` pada dex + `res/values/strings.xml` + smali. Tidak ada eksekusi/runtime SHAREit yang diamati; semua kesimpulan di bawah adalah **bukti statis**.

## Temuan utama: Ultra Fast Mode = 5 GHz personal hotspot / Wi-Fi Direct
UI & telemetri (dari `res/values/strings.xml` dan string dex):
- `asg` "Ultra Fast Mode", `asf` "Enabling 'Ultra Fast Mode'", `ash` "If the sender has the lightning icon on the connection page, please continue."
- `asl` "4 to 5 times", `asn`/`aso` klaim peningkatan kecepatan untuk sender/receiver.
- `b9f` "Prefer personal hotspot for faster speed"; `bb5` "ON means prefer current Wi-Fi network; OFF means create personal hotspot network for faster speed."
- `bb7`/`bb8` "Create hotspot using WIFI Direct to receive files"; `be5` "To create hotspot you need to allow location access"; `bah` "Encrypted hotspot for safe transferring."
- Event: `Tr_Dlg_Open5g`, `Tr_Dlg_Send5g`, `Tr_Dlg_Recv5g`, `Tr_Dlg_Progress5g`, `UF_SCClickCreate5GAP`, `UF_HotspotAutoClosed`, `HOTSPOT_5G_CREATE_SUCCESS`, `CONNECT_5G_HOTSPOT_SUCCESS`, `HOTSPOT_5G_CREATE_FAILED`, `switch_5g_ap_status`, `send_5g`, `receive_5g`, `key_prefer_use_hotspot`.
- Kelas: `com.lenovo.anyshare.share.discover.dialog.{Open,Sender,Receiver,Progress}FastModeTipsDialog`, `FastModeSwitchView`, `com.lenovo.anyshare.share.stats.Hotspot5GStats`, `TransferStats$NetworkType { AP, LAN, WIDI, NONE }`. Telemetri `ap_mode` bernilai `"5g"` bila `UserInfo.H == true`, selain itu `"2g"`.

Gate 5G (`si/f6i.n()`): menolak daftar model tertentu (`SM-A107F`, `SM-A207F`, `SM-A920F`, `SM-G885F`, `SM-M017F`, `SM-M205F`) lalu membaca konfigurasi `key_feature_5g_support_info` dari prefs `trans_settings` (`"true"`/`"false"`). Jadi UF tidak tersedia di semua perangkat.

## Tumpukan jaringan
- **AP / hotspot**: `WifiManager.startLocalOnlyHotspot()` (`si/qi7`) dan pemanggilan refleksi `setWifiApEnabled`/`setWifiApConfiguration` (`HotspotManager`, `si/s39`) untuk versi lama.
- **Wi-Fi Direct**: `WifiP2pManager.createGroup`, `setWifiP2pChannels`, `WifiP2pConnector` (`si/wgj`), status `INIT/CONNECTING/CONNECTED`, `removeGroup()`.
- **Izin kunci**: `CHANGE_WIFI_STATE`, `ACCESS_FINE_LOCATION`, `WAKE_LOCK`, `CHANGE_WIFI_MULTICAST_STATE`, `WRITE_SETTINGS`, `SYSTEM_ALERT_WINDOW`.
- **Handshake**: QR/SSID+password + IP lokal (`aj1`, `bdo`); VPN dimatikan (`b0d`, `akz` "Turn off VPN to transfer files").
- **Transport data**: HTTP/1.1 di atas link AP/WiFi Direct. Server Jetty tertanam (`org.eclipse.jetty.*` di `si/pcf`), penerima upload `multipart/form-data` (`si/kii`) mewajibkan `Content-Length` dan menolak `chunked encoding`, pengirim `HttpUtils` (`si/f79`, `si/e6a`, boundary `----JavaZnGpCtePMx0KrHw_G0Xl9Yefer8JZlRJSXe`), pengecualian `com.ushareit.net.http.TransmitException`, `ServerSocket` dengan `setSoTimeout(15000)` (`si/t84`).

Jadi bukan protokol UDP rahasia: **perbedaan utama ada di link (5 GHz langsung / AP sendiri, bebas kemacetan router 2,4 GHz), bukan di format file**. Klaim "4–5× lebih cepat" (`asl`) konsisten dengan perpindahan dari 2,4 GHz bersama ke 5 GHz eksklusif.

## Peran Bluetooth (kenapa wajib hidup)
Bukan jalur data — **out-of-band discovery / connection-assist**:
- Strings UI: `ax7` "Bluetooth is used to increase user connection speed", `bdj` "Simply enable Bluetooth for a quick connection without password", `bf2` "Open Bluetooth to quicken the connection speed", `d46` "uses low-power Bluetooth", `aiu` "Ask your friends to enable Bluetooth and set Visible to other devices".
- Status discovery `BaseSendScanPage$Status` memuat `CONNECTING_BLE` (terpisah dari `CONNECTING`/`CONNECTED`); log `BTConnectAssist`, `onMatchedInfo`.
- Gate: `ble_start_when_support_5g` + log `"not support 5g, no need start ble"` → BLE dinyalakan khusus untuk jalur 5 GHz/Ultra Fast.
- Implementasi: `BluetoothLeAdvertiser`, `BluetoothLeScanner`, `BluetoothGattServer` dengan service UUID `0000f100-0000-1000-8000-00805f9b34fb` dan karakteristik `aeaeff20/21`, `aeaeff30/31` (`si/oy0`); parser advertisement `BLEInfo` (`si/by0`); classic BT discovery `cfg_enable_bt_for_discover`, `bt_preconnect_delay_duration` (`si/zy0`); telemetri `BLE_AdvertiseResult`, `connect_ble_failed`, `trans_ble_max_open_duration`.
- Alur: BLE mencocokkan perangkat & membantu negosiasi koneksi AP/hotspot tanpa ketik password, lalu dibatasi/dimatikan setelah Wi-Fi terhubung; file tetap lewat HTTP di Wi-Fi.

Catatan batas: dari statis tidak terbukti isi payload BLE secara lengkap (mis. apakah SSID/password dikirim lewat GATT atau hanya token + info 5G); perlu packet capture/Sniffer BLE untuk memastikannya.

## Yang TIDAK terbukti dari statis
- Tidak ditemukan konfigurasi chunk/parallel-stream eksplisit per file di dex (mis. `chunk_size`, `max_conn`, `thread_count` untuk transfer). Article pihak ketiga menyebut multi-threading, tetapi bukti statis di build ini tidak mengonfirmasikannya; bisa jadi paralel antar-file atau dioptimasi di lapisan OS/link. Perlu packet capture saat SHAREit berjalan untuk memastikannya.
- Tidak ada pengujian runtime SHAREit di perangkat dalam sesi ini.

## Implikasi untuk Tetangga v1.1
- "Mode Kilat" = buat **hotspot / Wi-Fi Direct 5 GHz** (saat perangkat mendukung) atau AP 2,4 GHz langsung (bila tidak), lalu jalankan protokol HTTP yang sudah ada di subnet AP itu; minta izin location; hadiahkan kembali Wi-Fi rumah setelah selesai (`UF_HotspotAutoClosed`).
- GM01 hanya 2,4 GHz (802.11n, max link 150 Mbps), jadi tidak bisa 5 GHz — namun AP langsung 2,4 GHz tetap menghindari kemacetan router `AUZAN.` ch 13.
- Infinix X6833B kemungkinan dual-band → Infinix↔Infinix/PC bisa memanfaatkan 5 GHz penuh.
- Tetap butuh perbaikan independen: `WifiLock`, buffer socket besar, timeout 600 dtk, cleanup `.pending` saat gagal.
