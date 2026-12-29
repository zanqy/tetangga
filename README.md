# Tetangga

Bagikan file, foto, dan teks antar perangkat Android yang terhubung ke **Wi-Fi yang sama**. Tanpa akun, tanpa internet, tanpa cloud.

## Cara pakai
1. Pasang Tetangga di minimal dua perangkat pada Wi-Fi yang sama.
2. Buka aplikasi di kedua perangkat — daftar perangkat muncul otomatis dalam ~2 detik.
3. Di kartu perangkat: **Kirim file** atau **Kirim teks**. Bisa juga dari aplikasi lain lewat menu **Bagikan → Tetangga**.
4. Penerima menekan **Terima** (atau **Tolak**). File masuk ke folder `Downloads`.
5. Bintang di kartu perangkat = terima otomatis untuk perangkat itu (default mati).

## Yang dikerjakan
- Discovery otomatis via UDP broadcast + multicast (port 45876), `MulticastLock` dijaga saat aplikasi aktif.
- Transfer file/teks langsung perangkat-ke-perangkat via HTTP pada port ephemeral, streaming tanpa file sementara, disimpan ke `MediaStore.Downloads` (API 29+) atau `Downloads` + FileProvider (API 24–28).
- Multi-file, multi-penerima, progres + batal, Android Share Sheet, riwayat persisten, nama perangkat bisa diubah, persetujuan masuk + terima otomatis opsional.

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
