# Build APK tanpa komputer (pakai HP saja)

Prinsipnya: HP kamu browser-nya dipakai untuk menyuruh **komputer cloud gratis GitHub** yang menyusun APK. Kamu tidak perlu memasang Android Studio.

## Yang kamu butuhkan di HP

1. Browser (Chrome / Firefox)
2. Aplikasi **Termux** dari **F-Droid** (bukan Play Store, versi Play Store sudah usang)
3. Akun GitHub (gratis, daftar lewat browser HP)
4. File `handfx-android.zip` hasil unduhan dari sesi ini

---

## Langkah 1 — Buat akun & repo GitHub

1. Buka `https://github.com/signup` di browser HP, daftar pakai email kamu.
2. Setelah login, buka `https://github.com/new`.
3. Isi:
   - Repository name: `handfx-android`
   - Pilih **Public** (lebih mudah)
   - **Jangan** centang "Add a README" / "Initialize with a license" (biarkan kosong)
4. Klik **Create repository**.
5. Di halaman repo, klik tombol **Code** → salin URL `https://github.com/NAKAMU/handfx-android.git`.

## Langkah 2 — Buat Personal Access Token

1. Buka `https://github.com/settings/tokens`.
2. Klik **Generate new token** → **Generate new token (classic)**.
3. Nama: `hp-build`, expiration: 30 days.
4. Centang hanya **repo** (dan `workflow` kalau ada).
5. Klik **Generate token**, lalu **salin token-nya** (karakter panjang, hanya muncul sekali).

## Langkah 3 — Kirim project ke repo lewat Termux

Pasang Termux dari F-Droid, lalu di Termux jalankan satu per satu:

```sh
pkg update -y
pkg install -y git unzip curl
cd ~
unzip -d handfx-android /sdcard/Download/handfx-android.zip
cd handfx-android
git init
git remote add origin https://github.com/NAKAMU/handfx-android.git
git add .
git commit -m "HandFx Android project"
```

Saat diminta username/password:
- username = username GitHub kamu
- password = **token** dari Langkah 2 (bukan password akun)

Lalu:

```sh
git branch -M main
git push -u origin main
```

> Folder zip harus berisi folder `handfx-android` di dalamnya. Setelah `unzip`, masuk ke `~/handfx-android/handfx-android` kalau perlu (`ls` dulu untuk cek).

## Langkah 4 — Tunggu komputer cloud build

1. Buka `https://github.com/NAKAMU/handfx-android/actions` di browser HP.
2. Klik workflow **Build APK HandFx** yang sedang berjalan (lingkaran kuning).
3. Tunggu ±3–8 menit sampai jadi centang hijau.
4. Klik run tersebut → di bagian **Artifacts**, unduh **`handfx-debug-apk`** (zip).

## Langkah 5 — Pasang di HP

1. Buka file zip yang terunduh, ekstrak dengan file manager (mis. ZArchiver / Files by Google).
2. Akan ada file `app-debug.apk`.
3. Ketuk APK → pilih **Install**.
4. Jika diminta, aktifkan **Install unknown apps** untuk file manager/browser kamu.
5. Buka aplikasi **HandFx**, izinkan kamera.

---

## Kalau build gagal

- Buka halaman Actions → klik run yang merah → klik job **build** → lihat log merahnya.
- Error umum:
  - `SDK location not found` → pastikan workflow memakai `android-actions/setup-android@v3` (sudah ada).
  - `Could not resolve dependencies` → biasanya gangguan jaringan; klik **Re-run all jobs**.
  - `Gradle wrapper jar missing` → pastikan `gradle/wrapper/gradle-wrapper.jar` ikut ter-upload (sudah ada di zip).
- Bisa juga klik tombol **Run workflow** di halaman Actions untuk build ulang tanpa push.

## Catatan

- GitHub Actions gratis untuk repo publik (batas menit bulanan cukup untuk ini).
- Token hanya dipakai sekali saat `git push`; jangan bagikan ke siapa pun.
- Setelah APK terpasang, HP tidak butuh Termux/GitHub lagi untuk memakai aplikasi.
