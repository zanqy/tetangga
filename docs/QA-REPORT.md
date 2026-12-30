# QA Report — Tetangga v1.0

## Device matrix
- **EVERCOSS DiktiEdu GM01** — Android 11, 800×1280, Wi-Fi `192.168.1.4`, USB adb `358507050841537` (perangkat uji utama; tidak ada penghapusan file apa pun).
- **Laptop (peer uji protokol)** — `192.168.1.11`, emulator protokol Tetangga v1 (UDP 45876 broadcast/multicast + HTTP `/send`), dipakai sebagai perangkat kedua karena HP vivo tidak terdeteksi di adb/LAN saat pengujian.
- **HP Infinix X6833B** tidak terjangkau di LAN saat uji (8022/5555 tertutup); **HP vivo** tidak muncul di adb mDNS maupun port scan.

## Hasil alur (P0/P1 = 0 pada alur yang diuji)
| Alur | Perangkat | Hasil | Bukti |
|---|---|---|---|
| SHARE-01 discovery dua arah | GM01 ↔ laptop | PASS | GM01 menampilkan "Laptop Uji · Linux QA · 192.168.1.11"; peer laptop menerima pengumuman GM01 tiap 2 dtk; screenshot `gm01_home.png` bersih |
| SHARE-02 kirim file (GM01 → laptop) | GM01 → laptop | PASS | Share Sheet / `ACTION_SEND` stream `content://media/external/downloads/4314` → `recv_qa_kirim.txt` 204800 B, SHA-256 `83595d4f...` identik dengan sumber |
| SHARE-05 terima file (laptop → GM01) | laptop → GM01 | PASS | Dialog "qa_kirim.txt · text/plain · 200.0 KB" → Terima → `/sdcard/Download/qa_kirim.txt` 204800 B, SHA-256 `83595d4f...` cocok; HTTP 200 |
| SHARE-03 kirim teks (GM01 → laptop) | GM01 → laptop | PASS | Snackbar "Berhasil mengirim ke 1 penerima"; peer menerima isi teks, HTTP 200 |
| SHARE-03 terima teks (laptop → GM01) | laptop → GM01 | PASS | Dialog persetujuan → Terima → riwayat "Dari Laptop Uji / TesListFix / Diterima", tombol "Salin teks", HTTP 200 |
| SHARE-05 tolak kiriman | laptop → GM01 | PASS | Tombol Tolak → pengirim menerima `HTTP 403 Ditolak penerima`, riwayat mencatat status |
| SHARE-04 Share Sheet teks | GM01 → laptop | PASS | `ACTION_SEND` eksternal → dialog "Bagikan ke perangkat", peer tunggal otomatis terpilih → "Kirim sekarang" → peer menerima `ShareDariAplikasiLain` |
| SHARE-06 riwayat | GM01 | PASS | Entri keluar/masuk persisten setelah force-stop & buka ulang |
| SHARE-07 nama perangkat & terima otomatis | GM01 | PASS (UI) | Kolom nama, validasi kosong, bintang perangkat tersedia |

## Bug yang ditemukan & diperbaiki saat QA
1. **Permintaan masuk hilang dari antrean saat tombol Terima ditekan** — `ArrayDeque` + mutasi state Compose dari thread server menyebabkan callback persetujuan tidak dipanggil. Diperbaiki: semua antrean & state permintaan masuk dipindah ke main thread memakai `ArrayList<Pair<IncomingRequest, (Boolean)->Unit>>` (`TetanggaViewModel`).
2. **Penolakan kiriman memutuskan koneksi (TCP RST) sehingga pengirim tidak menerima 403** — body belum dikuras sebelum socket ditutup. Diperbaiki: `drain(input, size)` sebelum `sendResponse(403/408)`. Terbukti dengan `HTTP 403 Ditolak penerima`.
3. **Logcat bersih** — tidak ada `FATAL EXCEPTION` di PID aplikasi sepanjang alur di atas.

## Catatan v1.7 (notifikasi/dialog tidak lagi tembus)
- Keluhan: tema transparan membuat notif saling ketimbun. Perbaikan: `DialogSurface` jadi opak `#FF1E2A44` (dialog & AlertDialog tidak tembus), Snackbar kustom opak + padding kanan 96dp saat FAB tampil (tidak ketiban FAB), overlay progres bawah memakai `DialogSurface` opak. Terverifikasi screenshot GM01: snackbar "Mode Mandiri aktif (2,4 GHz)" solid, terpisah dari FAB.

## Catatan v1.6 (halaman sesi transfer penuh + animasi)
- Halaman khusus **TransferSessionScreen** untuk pengirim & penerima (bukan snackbar/overlay kecil): judul "Mengirim ke…/Menerima dari…" (berubah "Terkirim/Diterima" saat selesai), cincin progres animasi (`animateFloatAsState`), denyut ikon (`rememberInfiniteTransition`), persentase besar, "n dari m berkas", kecepatan + sisa waktu, daftar berkas per-item (menunggu / mengirim / terkirim / gagal), cancel/tutup, animasi centang spring saat selesai.
- Protokol batch: header baru `X-Tetangga-Batch-Id/-Index/-Total/-Bytes`; penerima menampilkan batch yang sama (Berkas 2 dari 3, dst) dan dialog persetujuan tetap muncul di atas halaman sesi (diekstrak ke `IncomingRequestDialog`). Chat teks tidak memunculkan halaman sesi (hanya transfer file).
- `ACTION_SEND_MULTIPLE` ditambahkan agar lintas-aplikasi bisa mengirim banyak file sekaligus.
- Bukti uji GM01 (penerima, batch 3 file dari laptop): layar "Menerima dari Laptop Uji · 1 dari 3 berkas · 14.9 KB / 231.0 KB · 6%" lalu selesai "3 dari 3 berkas · 231.0 KB / 231.0 KB · Selesai · 3 berkas diterima" dengan ketiga baris berstatus diterima. Dialog "Berkas 2 dari 3" dan "Berkas 3 dari 3" muncul di atas halaman sesi dan bisa diterima.

## Catatan v1.5 (tema Frosted Glass)
- Seluruh app di-reskin mengikuti preview `tetangga-ui-03`: latar gradasi `#1B3B6F → #6A4C93 → #E07A5F`, kartu kaca translusen `#29FFFFFF` + border putih 28%, teks putih, aksen putih dengan teks navy, dialog dark-glass `#F21E2A44`, nav bar translusen, status bar navy senada.
- Perbaikan teks hitam bawaan (LocalContentColor) lewat `Scaffold(contentColor = OnSurface)` + `CompositionLocalProvider`; judul top bar kini mengikuti tab (Perangkat/Ruangan/Berkas/Transfer/Pengaturan); bintang "terima otomatis" non-aktif dibuat redup 40% agar beda jelas dari yang aktif (amber).
- Diverifikasi di GM01 lewat screenshot: Perangkat, Berkas, Transfer — tidak ada panel putih sisa tema lama, heading "Berkas diterima" dsb terbaca putih, kartu kaca di semua tab.

## Catatan v1.4 (Mode Mandiri + BLE connection-assist)
- **Mode Mandiri** = jalur langsung antar dua perangkat **tanpa Wi-Fi ketiga, tanpa internet, tanpa pihak ketiga**: Wi-Fi Direct `DIRECT-Tt` (API 29+, 5 GHz bila didukung, fallback 2,4 GHz) atau `LocalOnlyHotspot` `Tetangga-Flash` (API 26+). Terverifikasi: GM01 `p2p0 192.168.188.202`, vivo `ap0 192.168.43.1`.
- **BLE connection-assist** (ala SHAREit `BTConnectAssist`): host mengiklankan GATT service `0000f101-...` berisi JSON `{ssid, pass, ip, name, band, bssid}`; client scan BLE → baca karakteristik → tampil kartu "Gabung". Terverifikasi **dua arah**: vivo menemukan `EVERCOSS GM01 · 2,4 GHz · DIRECT-Tt`, GM01 menemukan `vivo 1808 · Hotspot lokal · Tetangga-Flash` (log `onCharacteristicRead status=0 len=104`).
- **Bug yang ditemukan & diperbaiki saat uji:** `WifiP2pConfig.Builder` (API 29+) crash di vivo 8.1 → guard API; `onCharacteristicRead` signature API 33 vs lama → override kedua signature; GATT server ganda → guard `advActive`; `CHANGE_NETWORK_STATE` ditambahkan.
- **Keterbatasan jujur:** tombol **Gabung** otomatis belum berhasil menyambungkan ke AP tersembunyi (`LocalOnlyHotspot` / P2P GO) di unit ini — `WifiNetworkSpecifier` memunculkan "No devices found", `WifiManager.addNetwork(hiddenSSID=true)` mengembalikan `true` tetapi `wlan0` tetap di `AUZAN.`. Jadi sambungan langsung yang **terbukti jalan** saat ini tetap lewat **Salin info hotspot → sambung manual di Pengaturan Wi-Fi**; BLE mempercepat pertukaran SSID+sandi tanpa mengetik. Auto-join butuh penyesuaian lebih lanjut (mis. P2P `connect()` dengan WPS PIN atau menyiarkan SSID agar ter-scan).

## Catatan v1.3 (progres akurat, tab Transfer, notifikasi, pemutar media)
- **Root cause bar progres tidak akurat (v1.2 & sebelumnya):** `LanSender` melaporkan byte yang ditulis ke `HttpURLConnection.outputStream` (buffer socket), bukan byte yang benar-benar diterima penerima; bar bisa mencapai 100% lebih awal lalu diam menunggu HTTP 200, dan progres direset per file.
- **Perbaikan:** protokol ditambah header `X-Tetangga-Token` + `X-Tetangga-Progress-Port`; penerima mengirim UDP `TETANGGA_PROGRESS|<token>|<received>` tiap ~150 ms saat membaca body; pengirim menampilkan `min(bytesWritten, bytesConfirmed)`, agregat global lintas file/penerima, kecepatan (MB/s), ETA, dan status "Menunggu konfirmasi penerima".
- **Bukti terukur (GM01 → vivo, 8 MB):** sampel progres `1% @2,42 s`, `21% @5,03 s`, `73% @7,68 s`, selesai `@10,46 s` — monoton, tidak loncat ke 100%.
- **Notifikasi:** `NotificationChannel tetangga_transfer` muncul saat selesai (`Kiriman selesai · Berhasil mengirim 1 item`) dan saat berkas masuk (`Berkas diterima · qa_v13_video2.mp4 · Laptop Uji`), diverifikasi lewat `dumpsys notification`.
- **Tab Transfer:** menampilkan progres aktif + riwayat pengiriman (Terkirim / Dibatalkan / gagal) — diverifikasi di GM01.
- **Pemutar di aplikasi:** Media3 ExoPlayer 1.11.1 dipakai untuk video/audio (`qa_v13_video2.mp4` diputar di dialog pratinjau GM01; kontrol 00:03/00:03 terlihat), gambar memakai bitmap preview, teks ditampilkan penuh. `exifinterface` di-pin 1.3.7 (cached offline).
- **Bug UI yang ditemukan & diperbaiki:** `remember(vm.history.toList())` di `FilesTab`/`RoomTab` menyebabkan daftar tidak langsung segar saat kiriman baru masuk di GM01 (perlu pindah tab); dihapus agar langsung membaca `SnapshotStateList`.
- **Luar rumah (belum diimplementasi):** riset menunjukkan SHAREit sendiri **tidak** mengirim lewat internet/4G (Wi-Fi langsung / hotspot / Wi-Fi Direct, tanpa mobile data). Opsi yang direkomendasikan untuk lintas jaringan adalah overlay VPN Tailscale (sudah ada di laptop & HP Infinix) + target IP `100.x`, menunggu persetujuan arsitektur user.

## Catatan v1.2 (Ruangan, Berkas, Tandai perangkat, Tong sampah)
Unit test: **vivo 1808** (`4L6SBMJBY9IJBIJN`, Android 8.1, `192.168.1.3`) ↔ **EVERCOSS GM01** (`358507050841537`, Android 11, `192.168.1.4`), keduanya via USB adb.
- Pairing/auto-target: tandai perangkat di kedua sisi → FAB "Kirim" dan `ACTION_SEND` langsung ke perangkat ditandai tanpa chooser; "selalu terima" otomatis aktif (tanpa dialog persetujuan).
- Ruangan teks dua arah: `HaloVivoDariGM01` (GM01→vivo) & `BalasanDariVivo` (vivo→GM01) tampil di tab Ruangan masing-masing.
- Berkas & pratinjau: `sheet1.jpg` (88,8 KB) vivo→GM01 tampil dengan thumbnail + dialog pratinjau di tab Berkas.
- Tong sampah + validator: Hapus → konfirmasi → Sampah (1) → Pulihkan berhasil; Hapus permanen menonaktifkan tombol sampai checkbox "Saya sudah yakin…" dicentang; berkas fisik `/sdcard/Download/sheet1.jpg` tetap ada (aturan no-delete GM01 dipatuhi).
- **Kecepatan terukur (file 8.388.608 B, SHA-256 `652e4a1a…` cocok dua arah):**
  - vivo → GM01: **7,72 s = 1,03 MB/s (~8,2 Mbit/s)**
  - GM01 → vivo: **6,53 s = 1,22 MB/s (~9,8 Mbit/s)**
  - (baseline laptop → GM01 0,31–0,57 MB/s; GM01 → laptop 1,27 MB/s)
- Catatan: DocumentsUI vivo berfungsi normal (berbeda dari GM01); `ACTION_SEND` dengan URI `com.android.externalstorage.documents` dari `am start` tanpa grant Share Sheet ditolak Android 8.1 (`Permission Denial`), jadi uji kirim file vivo memakai picker aplikasi sendiri.

## Catatan v1.1 (Mode Kilat & optimasi)
- Mode Kilat aktif & terverifikasi di GM01: `Wi-Fi Direct · 2,4 GHz`, SSID `DIRECT-Tt`, sandi `tetangga12345678`, antarmuka `p2p0` `192.168.135.157`, status `P2P_CONNECTION_CHANGED CONNECTED`; fallback `LocalOnlyHotspot` menghasilkan `AndroidShare_*` di `ap0`. Matikan Mode Kilat → `p2p0`/`ap0` down, kembali ke `wlan0`.
- Perbaikan: `WAKE_LOCK` & `CHANGE_WIFI_STATE` ditambahkan (crash `SecurityException` saat first run Mode Kilat ditemukan & diperbaiki), `ServerSocket` + `Socket` buffer 1 MB, `TCP_NODELAY`, baca 600 dtk, `onResult` di catch agar banner tidak nyangkut, `IS_PENDING=0` saat gagal agar tidak ada berkas `.pending` tak terlihat.
- **Belum terverifikasi**: benchmark throughput langsung di atas P2P/Lohs (client laptop tidak bisa bergabung ke GO `DIRECT-Tt` karena SSID P2P tersembunyi dari scan STA biasa; `LocalOnlyHotspot` GM01 mengisolasi client dari IP owner → ping gagal). HP vivo tidak terdeteksi di adb/mDNS/ARP saat pengujian. Uji HP↔HP (Infinix X6833B ↔ GM01) menyusul saat perangkat bisa disambungkan.

## Known gaps (jujur)
- **Pemilih file sistem di GM01 (DocumentsUI `PickActivity`) tidak merespons ketukan pada item** pada build Android 11 ini: baris tidak clickable, tidak ada highlight/selection, dan `preview_icon` tidak membuka apa pun. Ini bug DocumentsUI perangkat, bukan launcher intent aplikasi (`GetMultipleContents` dan `OpenMultipleDocuments` keduanya menghasilkan tampilan yang sama). Kirim file lewat **Share Sheet dari aplikasi lain** (terbukti PASS) tetap berjalan. Di perangkat dengan DocumentsUI normal, tombol "Kirim file" memakai `OpenMultipleDocuments` standar.
- APK debug terpasang di GM01 (debug keystore); APK **release** memakai keystore berbeda sehingga update di GM01 memerlukan uninstall — tidak dilakukan karena aturan no-delete GM01.
- Transfer HTTP lokal tanpa TLS (hanya untuk Wi-Fi pribadi), batas 2 GB/file, dan timeout persetujuan 90 detik.
- Discovery/transfer lintas subnet, 4G, atau AP isolation tidak didukung.
- Uji HP-ke-HP fisik (Infinix / vivo) belum dilakukan karena perangkat tidak terjangkau saat sesi ini.
