# Protokol Tetangga v1 (LAN-only)

Semua perangkat berada di subnet Wi-Fi yang sama. Tidak ada server pusat, tidak ada akun, tidak ada internet.

## Identitas
Setiap instalasi menghasilkan `deviceId` UUID yang disimpan di SharedPreferences, serta `deviceName` yang bisa diubah pengguna (default: `Build.MODEL`).

## Discovery (UDP, port 45876)
Setiap 2 detik, tiap perangkat mengirim satu datagram JSON (UTF-8, ≤1 KB) ke:
- `255.255.255.255:45876` (broadcast)
- `239.255.42.99:45876` (multicast, TTL 1)

Format:
```json
{"v":1,"id":"<uuid>","name":"<nama>","model":"<Build.MODEL>","port":<httpPort>,"ts":<epochMs>}
```

Penerima membuka `DatagramSocket(null)` terikat `0.0.0.0:45876` (`SO_REUSEADDR = true`, `broadcast = true`), mengambil `MulticastLock` (`WifiManager.createMulticastLock("tetangga")`), dan bergabung ke grup `239.255.42.99`. Datagram dari `id` sendiri diabaikan. Peer yang tidak mengirim pengumuman selama 7 detik dianggap pergi dan dibuang dari daftar. Perubahan `deviceName` langsung tercatat pada pengumuman berikutnya.

## Transfer (HTTP/1.1, port ephemeral dari `ServerSocket(0)`)
Port ini diumumkan lewat UDP di atas. Satu permintaan per file/teks.

```
POST /send HTTP/1.1
X-Tetangga-Id: <uuid pengirim>
X-Tetangga-Name: <nama pengirim, URL-encoded UTF-8>
X-Tetangga-Kind: file | text
X-Tetangga-File-Name: <nama file, URL-encoded UTF-8>
X-Tetangga-File-Type: <MIME>
X-Tetangga-File-Size: <byte count>
Content-Length: <byte count>
Content-Type: application/octet-stream

<raw bytes file atau UTF-8 text>
```

Penerima:
1. Memeriksa `X-Tetangga-Id` terhadap daftar peer aktif (atau menerima dari IP yang sama bila pengumuman baru saja tertunda).
2. Jika `autoAccept` aktif untuk peer itu → lanjut langsung. Jika tidak → menampilkan permintaan masuk di UI dan menunggu keputusan Terima/Tolak maksimal 90 detik.
3. Tolak → `403 Forbidden`; timeout → `408 Request Timeout`.
4. Terima → streaming body langsung ke `MediaStore.Downloads` (file) atau menampilkan/menyimpan teks; balas `200 OK` setelah selesai. Tidak ada file sementara di disk.

Pengirim:
- Menghitung progress dari byte yang ditulis ke socket; mendukung pembatalan (`disconnect()` / tutup stream).
- Untuk N file, mengirim berurutan; kegagalan satu file dilaporkan per file, sisa bisa dilanjutkan atau diulang.

## Trade-off & batasan yang disengaja
- HTTP polos (tanpa TLS): lebih sederhana dan ringan di Android 11 RAM 1,9 GB; aman hanya di Wi-Fi pribadi yang dipercaya. Tidak untuk jaringan publik/hotel.
- Satu Wi-Fi / satu subnet: broadcast tidak menembus AP isolation atau guest network.
- Tidak ada enkripsi ujung-ke-ujung, tidak ada verifikasi PIN (bisa ditambahkan bila dipakai di jaringan bersama).
