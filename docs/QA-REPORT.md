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
