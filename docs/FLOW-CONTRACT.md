# Tetangga — Flow Contract

Produk: aplikasi Android untuk berbagi file, foto, dan teks antar perangkat yang terhubung ke Wi-Fi yang sama. Tanpa akun, tanpa internet, tanpa cloud.

Asumsi (inferensi dari permintaan user): dipakai di rumah/lab lokal pada 2+ perangkat Android dengan satu Wi-Fi; penerima harus menyetujui tiap kiriman secara default (auto-accept bisa dinyalakan per perangkat). User meminta "langsung jadi", sehingga keputusan desain di bawah adalah call kami, bukan hasil tanya-jawab.

## Non-goals
- Tidak mirroring layar, tidak remote control, tidak transfer lewat internet/4G/VPN.
- Tidak enkripsi TLS (HTTP lokal di jaringan pribadi; dicatat sebagai trade-off).
- Tidak sinkronisasi folder otomatis, tidak chat, tidak penyimpanan cloud.

## Alur

### SHARE-01: Menemukan perangkat di Wi-Fi yang sama
- Aktor: pengguna di perangkat A dan B (keduanya menjalankan Tetangga)
- Entry: membuka aplikasi
- Langkah: aplikasi mengumumkan identitas via UDP broadcast/multicast setiap 2 detik + mendengarkan pengumuman; daftar perangkat diperbarui otomatis; tombol "Segarkan" memicu pengumuman langsung
- Sukses: minimal 1 perangkat lain tampil dengan nama, model, IP, dan status "muncul"
- Gagal + pulih: Wi-Fi mati / tidak ada perangkat lain → banner status jelas + langkah "Pastikan Wi-Fi aktif dan Tetangga terbuka di perangkat lain" + tombol "Coba lagi"; izin multicast ditangani otomatis via MulticastLock
- Back/exit: keluar aplikasi menghentikan discovery; tidak ada data yang hilang
- Data: daftar peer di memory (id, name, model, ip, port, lastSeen)

### SHARE-02: Mengirim file / foto
- Aktor: pengirim A, penerima B
- Entry: tombol "Kirim file" di kartu peer atau FAB "Kirim file"
- Langkah: pilih 1..N file dari galeri/penyimpanan → pilih satu atau beberapa peer → kirim → progres per file → ringkasan hasil
- Sukses: penerima menyimpan file ke folder Downloads (MediaStore); pengirim mencatat "Terkirim" di riwayat
- Gagal + pulih: penerima menolak / timeout / Wi-Fi putus / file terlalu besar → pesan spesifik + "Coba lagi" + "Pilih peer lain"; tombol Batal tersedia saat transfer
- Back/exit: back dari layar pemilihan file kembali ke daftar perangkat; back saat transfer menampilkan konfirmasi sebelum membatalkan
- Data: file contents, entri riwayat terkirim

### SHARE-03: Mengirim teks / tautan cepat
- Aktor: pengirim A, penerima B
- Entry: tombol "Kirim teks" di kartu peer
- Langkah: ketik teks atau tempel tautan → kirim → penerima melihat kartu teks masuk dengan aksi "Salin" / "Buka tautan" / "Simpan ke catatan" (disimpan di riwayat)
- Sukses: teks tampil di penerima dan tercatat di riwayat
- Gagal + pulih: sama dengan SHARE-02, teks tetap ada di kolom input saat gagal
- Back/exit: back menyimpan draf teks sementara selama sesi
- Data: string teks, entri riwayat

### SHARE-04: Bagikan dari aplikasi lain (Android Share Sheet)
- Aktor: pengguna di aplikasi apa pun (galeri, browser, PDF, dll)
- Entry: "Bagikan..." → pilih Tetangga
- Langkah: langsung ke pemilih peer (tanpa konfirmasi ganda) → kirim dengan progres → selesai
- Sukses: seperti SHARE-02 / SHARE-03 sesuai tipe konten
- Gagal + pulih: tidak ada peer → empty state "Belum ada perangkat lain" + tombol "Buka Tetangga" + "Coba lagi"; peer menghilang saat kirim → error + pilih ulang
- Back/exit: back kembali ke aplikasi asal tanpa mengirim
- Data: URI yang dibagikan, entri riwayat

### SHARE-05: Menerima kiriman
- Aktor: penerima B
- Entry: permintaan masuk dari A (notifikasi + kartu permintaan di atas layar, aktif di tab mana pun)
- Langkah: lihat nama pengirim, nama file, ukuran, tipe → "Terima" atau "Tolak"; kalau auto-accept aktif untuk peer itu, langsung tersimpan tanpa prompt
- Sukses: file tersimpan di Downloads; penerima melihat toast "Diterima: <nama>" + tombol "Buka file" di riwayat; pengirim mendapat HTTP 200
- Gagal + pulih: penolakan → pengirim mendapat error "Ditolak penerima"; penyimpanan gagal → pesan jelas + "Coba kirim ulang"; timeout persetujuan 90 detik → koneksi ditutup dengan 408
- Back/exit: menutup kartu permintaan = menolak dengan alasan yang jelas pada tombolnya, bukan diam-diam
- Data: file di MediaStore Downloads, entri riwayat diterima

### SHARE-06: Riwayat
- Aktor: pengguna
- Entry: tab "Riwayat"
- Langkah: lihat daftar kiriman masuk/keluar (waktu, peer, nama/teks, status); file diterima bisa dibuka lewat "Buka"
- Sukses: riwayat tetap ada setelah app ditutup/dibuka ulang (SharedPreferences, append-only)
- Gagal + pulih: daftar kosong → empty state + tombol "Kirim file"
- Back/exit: kembali ke tab sebelumnya
- Data: riwayat lokal (append-only; tidak ada penghapusan file di perangkat)

### SHARE-07: Pengaturan identitas & preferensi
- Aktor: pengguna
- Entry: tab "Pengaturan" atau ikon edit di chip nama perangkat
- Langkah: ubah nama perangkat, nyalakan/matikan "Terima otomatis dari perangkat tepercaya" (default mati), lihat IP Wi-Fi & info versi
- Sukses: perubahan tersimpan dan langsung dipakai pada pengumuman UDP berikutnya
- Gagal + pulih: nama kosong → validasi inline, tidak menyimpan
- Back/exit: kembali ke tab sebelumnya; input yang belum disimpan dibuang dengan jelas
- Data: deviceId (UUID stabil), deviceName, autoAcceptTrusted (set id peer)
