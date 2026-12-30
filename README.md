# Tetangga

Bagikan file, foto, dan teks antar perangkat Android yang terhubung ke **Wi-Fi yang sama**. Tanpa akun, tanpa internet, tanpa cloud.

> **Tema v1.5:** Frosted Glass — gradasi biru→ungu→koral dengan kartu kaca translusen (lihat preview `tetangga-ui-03` di https://zanqy.github.io/preview/).

## Cara pakai
1. Pasang Tetangga di minimal dua perangkat pada Wi-Fi yang sama.
2. Buka aplikasi di kedua perangkat — daftar perangkat muncul otomatis dalam ~2 detik.
3. **Tandai perangkat** (centang di kartu perangkat): kirim berikutnya langsung ke perangkat itu tanpa memilih ulang, dan terima kiriman darinya otomatis. Bintang = atur "selalu terima" terpisah.
4. **Mode Kilat (opsional):** tekan **Aktifkan** di kartu Mode Kilat. Aplikasi membuat grup Wi-Fi Direct (5 GHz bila hardware mendukung, otherwise 2,4 GHz) atau hotspot lokal; bagikan SSID+sandi yang tampil ke perangkat lain agar terhubung langsung, lalu kirim file seperti biasa. Tekan **Matikan** setelah selesai untuk kembali ke Wi-Fi rumah. Mode Kilat memakai `WifiLock` + `WakeLock` selama sesi.
5. **Kirim file/teks:** tombol **Kirim** (langsung ke perangkat ditandai), **Kirim file**, **Kirim teks**, atau tahan lama file di aplikasi lain → **Bagikan → Tetangga**.
6. **Ruangan**: percakapan teks per perangkat; **Berkas**: pratinjau gambar/teks & berkas diterima, hapus ke **Tong sampah** (bisa dipulihkan; hapus permanen butuh centang validator). Berkas fisik di Downloads sengaja tidak dihapus.

## Yang dikerjakan
- Discovery otomatis via UDP broadcast + multicast (port 45876), `MulticastLock` dijaga saat aplikasi aktif.
- Transfer file/teks langsung perangkat-ke-perangkat via HTTP pada port ephemeral, streaming tanpa file sementara, disimpan ke `MediaStore.Downloads` (API 29+) atau `Downloads` + FileProvider (API 24–28).
- **v1.3**: progres akurat berbasis ACK byte dari penerima (UDP `TETANGGA_PROGRESS|<token>|<received>`) + agregat global, kecepatan & estimasi sisa waktu; tab **Transfer** (status aktif & riwayat); notifikasi selesai/gagal; pemutar **foto, video & musik** langsung di aplikasi (Media3 ExoPlayer).
- Multi-file, multi-penerima, progres + batal, Android Share Sheet, riwayat persisten, nama perangkat bisa diubah, persetujuan masuk + terima otomatis opsional.

- **Mode Mandiri** (v1.4): Wi-Fi Direct group (5 GHz diminta via `setGroupOperatingBand`, fallback 2,4 GHz) → `LocalOnlyHotspot`, tanpa Wi-Fi ketiga/internet; SSID+sandi+IP ditampilkan & diiklankan lewat BLE GATT (`0000f101-...`) agar perangkat lain menemukannya lewat tombol Cari/Gabung; `WifiLock`/`WakeLock`, socket 1 MB + `TCP_NODELAY`, timeout baca 600 dtk, cleanup `IS_PENDING` bila gagal. Auto-join ke AP tersembunyi belum stabil di semua OEM; sambung manual via SSID+sandi tetap tersedia.

## Batasan (disengaja, jujur)
- Hanya satu Wi-Fi / subnet yang sama; tidak menembus guest network / AP isolation dan tidak lewat 4G/VPN.
- Transfer memakai HTTP lokal tanpa TLS: cocok untuk jaringan rumah/pribadi yang dipercaya, **bukan** Wi-Fi publik.
- Persetujuan penerima berlaku hingga 90 detik; setelah itu pengirim mendapat pesan timeout.

## Build
```sh
JAVA_HOME=~/jdk21 ANDROID_HOME=~/Android/Sdk ./gradlew :app:assembleRelease
```
Release keystore: `tetangga-release.jks` (**lokal saja, tidak masuk git**; alias `tetangga`, store/key password `tetangga123`, bisa dioverride lewat `TETANGGA_STORE_PASS` di `local.properties`). **Simpan keystore ini** — build berikutnya harus memakai kunci yang sama agar bisa update-install.

Lihat `docs/FLOW-CONTRACT.md` untuk kontrak alur dan `docs/PROTOCOL.md` untuk spesifikasi protokol.
