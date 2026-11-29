# WatchVault — Simpan QRIS, Tiket QR & Foto Offline di Xiaomi Watch S4

Aplikasi pendamping HP + aplikasi jam mandiri untuk menyimpan **kode QRIS pembayaran, QR tiket kereta/bioskop/boarding pass, kartu member, atau foto** secara **100% offline** di **Xiaomi Watch S4** (HyperOS 2 / Xiaomi Vela, layar bulat `466×466` AMOLED) dan mengontrol seluruh isinya langsung dari HP!

Repository ini terdiri dari **2 komponen**:
1. **`android-app/` (`WatchVault.apk`)** — Aplikasi Android untuk mengunggah QR/foto dari Galeri (atau *Share* langsung dari WhatsApp, BCA, GoPay, KAI Access, dll.), mengatur **zoom crop tengah** untuk screenshot penuh, melihat **preview persis lingkaran Watch S4**, serta mengontrol daftar foto (**tambah, ubah judul, atur urutan naik/turun, hapus**).
2. **`watch-app/` (`WatchVault.rpk`)** — Aplikasi QuickApp untuk **Xiaomi Watch S4** yang mengunduh dan menyimpan semua foto secara permanen di penyimpanan internal jam (`@system.file` + `@system.storage`), dilengkapi **Mode Scan Terang Maksimal** sekali tap.

---

## Fitur Utama

- **100% Offline di Jam (`@system.file` + `@system.storage`):**
  - Begitu disinkronkan sekali dari HP, seluruh QR & foto tersimpan permanen di memori internal Xiaomi Watch S4.
  - Tetap bisa dibuka instan di kasir / gerbang stasiun / basement mall walaupun Bluetooth terputus atau tanpa sinyal internet.
- **Mode Scan QR Terang Maksimal (`@system.brightness`):**
  - **Tap gambar QR sekali** di layar jam untuk masuk ke tampilan layar putih penuh (`318×318` tepat di dalam lingkaran `466×466` tanpa sudut terpotong), otomatis menaikkan kecerahan ke **maksimal (`255`)**, dan menjaga layar tetap menyala agar mesin scanner membaca dalam sekejap. Tap lagi untuk kembali ke kecerahan normal.
- **Kontrol Penuh dari HP (`WatchVault.apk`):**
  - **Upload dari Galeri** atau **Share langsung** dari aplikasi lain (Galeri / WhatsApp / Mobile Banking / Aplikasi Tiket).
  - **Live Preview Bulat Watch S4 + Zoom Crop (`1.0x` – `2.0x`):** Memudahkan memotong screenshot layar penuh QRIS/tiket supaya kotak QR tampil besar dan tajam di jam.
  - **Kategori & Mode Tampilan:** `QRIS` (hijau), `TIKET` (kuning), `FOTO` (biru), serta opsi **Mode QR (bingkai putih tajam)** vs **Mode Foto (penuh)**.
  - **Atur Urutan (`▲ Naik` / `▼ Turun`), `Edit`, dan `Hapus`:** Item yang dihapus di HP otomatis ikut terhapus dari penyimpanan internal jam saat sinkronisasi.
- **Sinkronisasi Hybrid Direct-IP + Cloud (Anti-Putus & Tanpa Batas Kuota):**
  - **Jalur Utama (Direct HP `:18766`):** Jam terhubung langsung ke server HTTP lokal di HP lewat jembatan Bluetooth SPP (cepat, tanpa DNS berulang, tanpa batas rate-limit `429`).
  - **Discovery & Cadangan Cloud (`textdb.dev` + `litterbox.catbox.moe`):** Otomatis menemukan IP HP saat berpindah Wi-Fi ↔ 4G/5G sekaligus menjadi cadangan unduh foto.
  - Antrean unduh berjalan **1 foto per waktu (sekuensial)** agar pipa Bluetooth SPP tetap stabil dan ringan.

---

## Aplikasi & Alat yang Dibutuhkan

### Di PC / Laptop (untuk Build)
1. **Node.js** (v18+) & `npm`
2. **`aiot-toolkit` (`2.0.5`)** — compiler resmi Xiaomi Vela QuickApp untuk build `WatchVault.rpk`
3. **JDK 11 / 21** (`javac`, `keytool`) + **Android SDK** (`platforms/android-35`, `build-tools/35.0.0`, dan `adb`) untuk build `WatchVault.apk`

### Di HP Android
1. **WatchVault (`WatchVault.apk`)** — aplikasi pengelola QR & foto hasil build dari folder `android-app/`.
2. **Notify for Xiaomi (Mi Band 8–11 / Watch S4)** — dipakai untuk **memasang (sideload) file `WatchVault.rpk`** ke Xiaomi Watch S4 *(karena Mi Fitness resmi tidak menyediakan menu pasang `.rpk` dari file lokal)*.
3. **Mi Fitness** *(opsional untuk pemakaian harian)*:
   - Saat memasang `.rpk` lewat Notify, tutup/nonaktifkan sementara Mi Fitness agar koneksi Bluetooth tidak bentrok.
   - Setelah `WatchVault.rpk` terpasang di jam, kamu bebas tetap memakai **Notify for Xiaomi** **atau pindah balik ke Mi Fitness** — aplikasi di jam tetap tersimpan dan sinkronisasi tetap berjalan lewat jembatan Bluetooth bawaan Mi Fitness.

---

## Konfigurasi `.env` (Wajib Sebelum Build)

Token channel sinkronisasi (`VAULT_TOPIC`) disimpan di file `.env` lokal agar bersifat privat untuk masing-masing pengguna dan **tidak ikut ter-commit ke Git**.

1. Clone repository ini:
   ```bash
   git clone https://github.com/Nurdiansyah-Pratama/WatchVault-Xiaomi-Watch-S4.git
   cd WatchVault-Xiaomi-Watch-S4
   ```
2. Salin `.env.example` menjadi `.env`:
   ```bash
   cp .env.example .env
   ```
   *(Windows PowerShell: `Copy-Item .env.example .env`)*
3. Buka `.env` lalu ganti `VAULT_TOPIC` dengan string acak unik milik kamu sendiri:
   ```env
   VAULT_TOPIC=watchvault_acak_unik_12345abcde
   VAULT_PORT=18766
   ```
4. Generate konfigurasi untuk aplikasi Jam & HP sekaligus:
   ```bash
   node scripts/gen-config.js
   ```
   Perintah ini otomatis membuat `watch-app/src/config.js` dan `android-app/src/com/watchvault/app/VaultConfig.java` (keduanya di-ignore Git agar rahasia tidak bocor).

---

## Cara Build

### 1. Build Aplikasi Jam (`WatchVault.rpk`)
```bash
cd watch-app
npm install
npm run build
```
File hasil build tersedia di:
```text
watch-app/dist/com.watchvault.s4.debug.1.0.0.rpk
```
*(Disarankan di-rename menjadi `WatchVault.rpk` agar mudah dicari saat memasang di HP.)*

### 2. Build Aplikasi Android (`WatchVault.apk`)
Pastikan `node scripts/gen-config.js` sudah dijalankan, lalu compile dengan Android SDK (`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`):

```powershell
# Contoh di Windows PowerShell (sesuaikan path Android SDK kamu)
$sdk  = "$env:LOCALAPPDATA\Android\Sdk"
$bt   = "$sdk\build-tools\35.0.0"
$jar  = "$sdk\platforms\android-35\android.jar"
$root = ".\android-app"

New-Item -ItemType Directory -Force "$root\build\gen","$root\build\classes","$root\build\dex","$root\dist" | Out-Null
& "$bt\aapt2.exe" compile --dir "$root\res" -o "$root\build\res.zip"
& "$bt\aapt2.exe" link -I $jar --manifest "$root\AndroidManifest.xml" --java "$root\build\gen" -o "$root\build\unsigned.apk" "$root\build\res.zip" --auto-add-overlay

$java = Get-ChildItem -Recurse "$root\src","$root\build\gen" -Filter "*.java" | Select-Object -ExpandProperty FullName
javac -source 11 -target 11 -classpath $jar -d "$root\build\classes" $java
$cls  = Get-ChildItem -Recurse "$root\build\classes" -Filter "*.class" | Select-Object -ExpandProperty FullName
& "$bt\d8.bat" --lib $jar --output "$root\build\dex" $cls

Push-Location "$root\build\dex"
jar uf "$root\build\unsigned.apk" classes.dex
Pop-Location

& "$bt\zipalign.exe" -f 4 "$root\build\unsigned.apk" "$root\build\aligned.apk"
keytool -genkeypair -keystore "$root\build\debug.keystore" -storepass android -alias watchvault -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=WatchVault,O=WatchVault,C=ID"
& "$bt\apksigner.bat" sign --ks "$root\build\debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$root\dist\WatchVault.apk" "$root\build\aligned.apk"
```

---

## Tata Cara Pemasangan

### A. Pasang `WatchVault.apk` di HP Android
1. Salin `android-app/dist/WatchVault.apk` ke HP lalu install (atau jalankan `adb install -r android-app/dist/WatchVault.apk`).
2. Buka aplikasi **WatchVault** dan izinkan notifikasi agar layanan server lokal (`port 18766`) bisa aktif saat sinkronisasi.
3. *(Opsional)* Atur baterai **WatchVault** ke **Tidak dibatasi (Unrestricted)** jika sering dipakai sinkronisasi di latar belakang.

### B. Pasang `WatchVault.rpk` di Xiaomi Watch S4
1. Salin `WatchVault.rpk` ke folder **`Download`** di penyimpanan HP.
2. Buka **Notify for Xiaomi** di HP dan pastikan Xiaomi Watch S4 berstatus **Tersambung**.
3. Masuk ke tab **Perangkat → Perbarui firmware → Aplikasi pihak ketiga (rpk)**.
4. Cari dan pilih file **`WatchVault.rpk`** → setelah muncul **"File aplikasi valid!"**, tekan **Pasang** hingga mencapai **100% ("Pembaharuan berhasil")**.

---

## Cara Pakai & Kontrol Sehari-hari

1. **Tambah QR / Foto di HP:**
   - Buka **WatchVault** di HP → tekan **`+ UPLOAD QR / FOTO`** (atau langsung **Share** gambar dari Galeri / WhatsApp / Aplikasi Bank / Tiket ke **WatchVault**).
   - Isi nama (mis. `QRIS BCA`, `Tiket KAI`), pilih kategori, atur **Zoom (`1.0x` – `2.0x`)** bila perlu sambil melihat preview lingkaran Watch S4, lalu tekan **`UPLOAD KE VAULT`**.
2. **Sinkronkan ke Jam:**
   - Buka aplikasi **WatchVault** di **Xiaomi Watch S4** lalu tekan **`SYNC DARI HP`** (atau tombol **`SYNC`**).
   - Tunggu beberapa detik hingga jam bergetar dan menampilkan status selesai — setelah itu semua QR & foto sudah tersimpan **offline** di memori jam!
3. **Tampilkan Saat Membayar / Scan Tiket:**
   - Buka **WatchVault** di jam → pilih kartu dengan **`◀` / `▶`** atau tombol **`LIST`**.
   - **Tap gambar QR sekali** untuk **Mode Scan Terang Maksimal** (layar putih penuh + kecerahan maksimal). Tap lagi untuk kembali.
4. **Edit / Ubah Urutan / Hapus dari HP:**
   - Gunakan **`▲ Naik` / `▼ Turun`**, **`Edit`**, atau **`Hapus`** di aplikasi **WatchVault** HP, lalu tekan **`SYNC`** sekali di jam agar isi jam otomatis ikut berubah.

---

## Project Xiaomi Watch S4 Lainnya

- **NothingAI (AI Chat Model GPT):** [Nurdiansyah-Pratama/NothingAI](https://github.com/Nurdiansyah-Pratama/NothingAI)
- **GeminiAI (AI Chat Model Gemini):** [Nurdiansyah-Pratama/AI-for-smartwatch](https://github.com/Nurdiansyah-Pratama/AI-for-smartwatch)
- **WatchNav (Navigasi Google Maps + Peta Jalur Live):** [Nurdiansyah-Pratama/Navigation-For-Smartwatch](https://github.com/Nurdiansyah-Pratama/Navigation-For-Smartwatch)
