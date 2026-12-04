# HandFx Android (Kotlin)

Versi Android dari `hand_effects.py`. Memakai **CameraX** + **MediaPipe Tasks Vision — Hand Landmarker** dengan gestur yang sama persis seperti script Python.

## Gestur

| Gestur | Efek |
|---|---|
| Jempol ke bawah, 4 jari mengepal | Hujan + petir |
| Jempol + telunjuk disatukan | Hati |
| Dua tangan membentuk hati | Hati dari titik tengah |
| Metal/rock (telunjuk + kelingking) | Disko + laser |

## Build & jalankan

1. Buka folder ini dengan **Android Studio** (Android SDK Platform 35 + build-tools terpasang), atau lewat terminal:

   ```bash
   ./gradlew assembleDebug
   ```

   Butuh **JDK 17**.

2. Pasang ke HP (USB debugging aktif):

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

   Atau langsung tombol **Run** di Android Studio.

3. Izinkan akses kamera saat diminta. Model `hand_landmarker.task` sudah ada di `app/src/main/assets/` (SHA-256 `fbc2a300...cde1`), jadi tidak perlu download lagi.

## Struktur

- `Gestures.kt` — port 1:1 dari logika gestur Python (`fingers_up`, `is_thumb_down`, `is_finger_heart`, `is_rock`, `two_hand_heart`).
- `FxRenderer.kt` — efek visual dengan Android Canvas: hujan, petir, partikel hati, disko, laser, sparkle.
- `MainActivity.kt` — CameraX `ImageAnalysis`, konversi YUV→Bitmap, rotasi + mirror, `detectAsync`, dan update `ImageView`.

## Penyesuaian

- Resolusi proses: `Size(640, 480)` di `MainActivity.startCamera()` — kecilkan untuk HP low-end.
- Jumlah hati maksimal: `70` di `FxRenderer` (`hearts.size < 70`).
- Kerapian hati: `tick % 2 == 0` di `FxRenderer`.
- Kecepatan/efek disko: `discoI += ... dt * 5f`, warna `hue = now / 20L`.
- Versi MediaPipe: `com.google.mediapipe:tasks-vision:0.10.35` di `app/build.gradle.kts`; bisa diganti `latest.release`.

## Catatan

- Kamera depan otomatis dicerminkan agar terasa seperti cermin; jika tidak ada kamera depan, aplikasi memakai kamera belakang.
- GPU delegate dicoba lebih dulu; kalau gagal otomatis fallback ke CPU.
- Frame dibuang (`STRATEGY_KEEP_ONLY_LATEST` + `detectAsync`) supaya tidak menumpuk — sama seperti `HOLD_TIME` di versi Python.
- **Bedanya dengan script Python:** efek *selfie segmentation* (badan diberi cahaya warna-warni) belum diport. Disko di versi ini memakai color-wash + laser seluruh frame. Kalau mau, tambahkan `ImageSegmenter` dengan model `selfie_segmenter.tflite` dan mask-nya dipakai di `FxRenderer`.
- Tidak ada tombol UI; aplikasi langsung berjalan setelah kamera aktif.
