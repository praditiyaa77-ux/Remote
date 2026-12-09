# PROGRESS.md — NEXUS Remote

Terakhir diperbarui: 10 Desember 2026

## Keputusan
- Tanpa VPS. GitHub = pusat source code, GitHub Actions = build APK otomatis.
- Controller: Android 16. Client: Android 15.
- Stack: Kotlin, Jetpack Compose, WebRTC, Room Database.
- Koneksi harus jalan di keduanya: satu Wi-Fi dan beda jaringan (Wi-Fi/data seluler).
- Build: dua APK sekaligus (Controller + Client) setiap push.

## Sudah diimplementasikan
### Fase 1 (scaffold)
- Gradle multi-modul `:shared`, `:controller`, `:client`; version catalog; workflow `build-controller.yml` dan `build-client.yml` (artifact `nexus-*-debug-apk`).

### Fase 2 (pairing + koneksi P2P)
- `shared/signal/SignalCodec`: SDP -> JSON -> GZIP -> Base64URL, format `NXR1:<data>` (muat di QR dan mudah ditempel lewat chat).
- `shared/rtc/PeerLink`: WebRTC data channel `nexus`, signaling manual non-trickle (tunggu ICE selesai maks 7 dtk), state `LinkState`, kirim/terima teks.
- `shared/rtc/IceConfig`: STUN Google; TURN opsional dari gradle property `nexusTurnUrl/nexusTurnUser/nexusTurnPass` atau env `NEXUS_TURN_URL/USER/PASS` (di workflow dari GitHub Secrets).
- `shared/pairing`: `QrCode` (ZXing), `PairingViewModel` (state pairing, ping/pong RTT).
- `shared/ui/PairingScreen`: layar pairing dipakai bersama Controller dan Client (tampil QR, pindai QR via Google code scanner, salin/tempel kode sebagai cadangan).
- APK dibatasi `arm64-v8a` agar lebih kecil.

## Alur pairing (tanpa server)
1. Client: "Buat QR undangan" -> menampilkan QR offer.
2. Controller: "Pindai QR Client" -> menampilkan QR jawaban (answer).
3. Client: "Pindai QR jawaban" -> data channel terbuka, status "Terhubung". Tombol "Kirim ping" mengukur RTT.
Untuk beda jaringan jarak jauh, kode bisa disalin lalu dikirim lewat chat (tempel di kolom yang tersedia).

## Kondisi arsitektur saat ini
```text
nexus-remote/
├── controller/  (MainActivity -> PairingScreen(CONTROLLER))
├── client/      (MainActivity -> PairingScreen(CLIENT))
├── shared/
│   ├── signal/SignalCodec.kt
│   ├── rtc/{PeerLink,IceConfig}.kt
│   ├── pairing/{PairingViewModel,QrCode}.kt
│   └── ui/PairingScreen.kt
├── .github/workflows/{build-controller,build-client}.yml
└── gradle/libs.versions.toml
```
Belum ada: Room, foreground service, fitur remote (layar/sentuhan/file), simpan perangkat terpercaya.

## Bug / risiko tertunda
- Belum pernah dikompilasi (tidak ada akses jaringan/Gradle di sini). Build pertama di Actions bisa memunculkan galat kompilasi atau versi dependensi (terutama `io.github.webrtc-sdk:android:125.6422.07` dan API `PeerConnection.Observer`); kirim lognya untuk diperbaiki.
- Pemindai QR memakai Google code scanner, butuh Google Play Services di HP.
- Koneksi hanya hidup selama aplikasi aktif (belum ada foreground service); pairing harus diulang tiap kali.
- Beda jaringan tanpa TURN bisa gagal pada NAT ketat (data seluler). Kredensial TURN yang dibakar ke APK bisa dibaca orang; nanti ganti ke kredensial berumur pendek.
- Kode pairing berisi alamat IP perangkat; jangan dibagikan ke publik.
- Belum ada autentikasi/enkripsi lapis aplikasi di atas DTLS bawaan WebRTC, dan belum ada konfirmasi pairing di sisi pengguna.
- APK masih debug; belum ada Gradle wrapper.

## Langkah berikutnya (menunggu konfirmasi)
- Tahap sebelum Fase 3: tes Fase 2 di dua HP (satu Wi-Fi, lalu beda jaringan), laporkan hasil/log build.
- Fase 3 (usulan): foreground service agar koneksi bertahan, Room untuk menyimpan perangkat terpercaya, protokol pesan terstruktur (versi, perintah), lalu fitur remote pertama.
- Perlu diputuskan: fitur remote yang diinginkan dan layanan TURN.
