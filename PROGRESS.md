# PROGRESS.md — NEXUS Remote

Terakhir diperbarui: 10 Desember 2026

## Keputusan
- Tanpa VPS. GitHub = pusat source code, GitHub Actions = build APK otomatis.
- Controller: Android 16. Client: Android 15.
- Stack: Kotlin, Jetpack Compose, WebRTC, Room Database (Room belum dipakai).
- Koneksi harus jalan di keduanya: satu Wi-Fi dan beda jaringan (Wi-Fi/data seluler).
- Build: dua APK sekaligus (Controller + Client) setiap push.
- Fitur inti: kontrol penuh HP Client (lihat layar + sentuh/geser/navigasi) tanpa Google Family Link,
  memakai MediaProjection (screen capture) + AccessibilityService (eksekusi gestur), bukan API privat Family Link.

## Sudah diimplementasikan
### Fase 1 (scaffold)
Gradle multi-modul `:shared`, `:controller`, `:client`; workflow `build-controller.yml` / `build-client.yml`.

### Fase 2 (pairing + koneksi P2P)
`SignalCodec`, `PeerLink` dasar (data channel), `IceConfig` (STUN + TURN opsional via secrets), `PairingViewModel`/`PairingScreen` awal, UI gelap bertema.

### Fase 3 (kontrol penuh HP Client) — BARU
- `control/ControlProtocol`: pesan JSON ringan (`Hello`, `Tap`, `Swipe`, `Key`) lewat data channel yang sama, dibedakan awalan `NXC1:`.
- `accessibility/NexusAccessibilityService`: eksekusi tap/swipe (`dispatchGesture`) dan tombol Back/Home/Recents (`performGlobalAction`). Expose `ready: StateFlow<Boolean>` dan `isEnabledInSettings()`. Konfigurasi di `res/xml/nexus_accessibility_config.xml`.
- `rtc/ScreenShare`: membungkus `ScreenCapturerAndroid` (WebRTC) dari Intent izin MediaProjection menjadi `VideoTrack`.
- `service/ScreenShareService`: foreground service tipe `mediaProjection` dengan notifikasi tetap (wajib dari Android, tidak bisa disembunyikan).
- `rtc/PeerLink`: ditambah `DefaultVideoEncoderFactory/DecoderFactory` (pakai `NexusEgl` bersama), `createOfferWithScreenShare(...)`, `remoteVideoTrack: StateFlow<VideoTrack?>` dari `onAddTrack`/`onTrack`.
- `pairing/PairingViewModel`: sekarang menerima `role: DeviceRole` (lewat `PairingViewModelFactory`); `beginScreenShare()` (Client), `sendTap/sendSwipe/sendKey` (Controller), `handleControl()` merutekan pesan masuk sesuai peran, `announceScreenSize()` mengirim resolusi layar asli Client setelah terhubung.
- `ui/RemoteScreenView`: `SurfaceViewRenderer` WebRTC dibungkus `AndroidView`, deteksi tap/drag dinormalisasi (0..1) lalu dikirim sebagai perintah.
- `ui/PairingScreen`: Client punya alur baru di `Step.IDLE` — cek Layanan Aksesibilitas aktif (jika belum, tombol buka Pengaturan), lalu tombol "Minta izin rekam layar" (`MediaProjectionManager` + `rememberLauncherForActivityResult`). Controller saat `CONNECTED` menampilkan layar Client langsung + tombol Back/Home/Recents. Client saat `CONNECTED` menampilkan status "Sedang dikendalikan".
- Manifest Client: izin `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `POST_NOTIFICATIONS`; deklarasi `NexusAccessibilityService` dan `ScreenShareService`. `MainActivity` Client meminta izin notifikasi runtime di Android 13+.

## Batas yang sengaja tidak dilewati (proteksi sistem Android, bukan pilihan desain)
- Notifikasi "sedang membagikan layar" selalu tampil selama MediaProjection aktif — tidak bisa disembunyikan atau dibuat senyap total.
- Layanan Aksesibilitas harus diaktifkan manual oleh pengguna di Pengaturan; untuk APK sideload, Android akan meminta "Izinkan pengaturan terbatas" dulu sebelum tombol aktifkan muncul.
- Izin rekam layar harus disetujui ulang setiap sesi MediaProjection baru (tidak permanen).
Aplikasi tidak mencoba melewati ketiganya.

## Kondisi arsitektur saat ini
```text
shared/
├── signal/SignalCodec.kt
├── rtc/{PeerLink,IceConfig,ScreenShare}.kt   (NexusEgl juga di ScreenShare.kt)
├── control/ControlProtocol.kt
├── accessibility/NexusAccessibilityService.kt
├── service/ScreenShareService.kt
├── pairing/{PairingViewModel,QrCode}.kt
└── ui/{NexusTheme,PairingScreen,RemoteScreenView}.kt
controller/  → PairingScreen(CONTROLLER)
client/      → PairingScreen(CLIENT), manifest izin+service tambahan
```

## Bug / risiko tertunda — PENTING, belum pernah dikompilasi
Kode ini ditulis tanpa akses compiler/jaringan di sesi ini. Yang paling berisiko meleset saat build pertama:
1. Signature persis `ScreenCapturerAndroid` dan `initialize(...)` pada versi `io.github.webrtc-sdk:android:125.6422.07` yang dipakai — bisa beda per versi build WebRTC. Perlu dicek di build log.
2. `PeerConnection.Observer.onTrack` / `onAddTrack` — versi AOSP WebRTC kadang hanya expose salah satu; ada dua override untuk jaga-jaga, tapi mungkin perlu disesuaikan.
3. Skala sentuhan: `ControlMessage` pakai koordinat ternormalisasi (0..1) dikalikan resolusi layar asli Client (`DisplayMetrics.widthPixels/heightPixels`), bukan resolusi video capture (yang sama, tapi beda rasio orientasi/rotasi bisa meleset — belum menangani rotasi layar saat berjalan).
4. Resolusi capture memakai resolusi layar penuh tanpa downscale — bandwidth tinggi pada koneksi beda jaringan lambat; belum ada penyesuaian bitrate/resolusi adaptif.
5. Urutan dispose saat reset: `ScreenShare.stop()` dipanggil sebelum `link.reset()` di ViewModel, tapi beberapa resource masih bisa balapan saat proses lifecycle Android (rotasi layar, app background) — belum dikeraskan untuk kematian proses.
6. Belum ada enkripsi/autentikasi tambahan di atas DTLS bawaan WebRTC, dan belum ada konfirmasi "terima koneksi ini?" di sisi Client sebelum kontrol dimulai (begitu offer+jawaban selesai, kontrol langsung aktif).
7. TURN tetap opsional; tanpa TURN, beda jaringan dengan NAT ketat bisa gagal connect sama sekali (bukan hanya lambat).
8. APK masih debug; belum ada Gradle wrapper; belum ada tes di perangkat nyata.

## Langkah berikutnya (menunggu konfirmasi)
- Push ke GitHub, jalankan build, kirim log kalau gagal — kemungkinan besar ada penyesuaian kecil di `ScreenShare.kt`/`PeerLink.kt` yang perlu diperbaiki begitu compiler menolak signature WebRTC yang meleset.
- Tes manual di dua HP: aktifkan Aksesibilitas di Client, pindai QR, coba tap/swipe dari Controller.
- Setelah stabil, usulan Fase 4: konfirmasi eksplisit di Client sebelum kontrol dimulai, kirim perintah teks/clipboard, bitrate/resolusi adaptif, dan foreground service di sisi Controller agar sesi tidak putus saat layar Controller mati.
