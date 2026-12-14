<div align="center">

<br />

<img src="app/src/main/res/drawable-nodpi/img_ace_pro_studio.webp" alt="AceFlash Studio Companion for Insta360 Ace Pro 2" width="560" />

<h1>AceFlash</h1>

<p>
  <strong>Wireless Automated Photo Flash &amp; Video Fill-Light untuk Insta360 Ace Pro 2</strong><br />
  Ubah HP Android nganggur jadi flash kamera otomatis lewat Bluetooth Low Energy (BLE). Ringan, presisi, dan 100% offline.
</p>

<br />

<p>
  <a href="https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.0.apk">
    <img src="https://img.shields.io/badge/DOWNLOAD_APK-v1.5.0_(6.2_MB)-F5A524?style=for-the-badge&logo=android&logoColor=0B0803" alt="Download AceFlash v1.5.0 APK" />
  </a>
  &nbsp;
  <a href="https://github.com/be-yourself-never-surrender/AceFlash/releases/latest">
    <img src="https://img.shields.io/badge/GITHUB_RELEASES-v1.5.0-22D39B?style=for-the-badge&logo=github&logoColor=041610" alt="GitHub Releases v1.5.0" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Version-1.5.0-18191E?style=flat-square&labelColor=090A0D" alt="Version 1.5.0" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(API_26)-18191E?style=flat-square&labelColor=090A0D" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Size-6.2_MB-18191E?style=flat-square&labelColor=090A0D" alt="APK Size 6.2 MB" />
  <img src="https://img.shields.io/badge/Offline-100%25_(No_Internet_Permission)-18191E?style=flat-square&labelColor=090A0D" alt="100% Offline" />
  <img src="https://img.shields.io/badge/BLE-BE80_%2B_CE80-18191E?style=flat-square&labelColor=090A0D" alt="Insta360 BLE" />
</p>

<p>
  <a href="#unduh--pasang">Unduh &amp; Pasang</a> &nbsp;&middot;&nbsp;
  <a href="#fitur-utama">Fitur Utama</a> &nbsp;&middot;&nbsp;
  <a href="#6-gaya-kilat-studio">Gaya Kilat</a> &nbsp;&middot;&nbsp;
  <a href="#cara-menghubungkan-ke-ace-pro-2">Cara Konek</a> &nbsp;&middot;&nbsp;
  <a href="#sinkronisasi-ble-real-time">Alur Timing</a> &nbsp;&middot;&nbsp;
  <a href="#build-dari-source">Build</a>
</p>

</div>

---

## Unduh & Pasang

| Paket | Versi | Ukuran | Kompatibilitas | Unduhan Langsung |
| :--- | :--- | :--- | :--- | :--- |
| `AceFlash-v1.5.0.apk` | **v1.5.0** | `6.2 MB` | Android 8.0+ semua merk (multi-level LED aktif di Android 13+) | [**Download APK**](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.0.apk) |

1. Klik tombol **[DOWNLOAD APK v1.5.0](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.0.apk)** di atas (atau melalui menu [Releases](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest)).
2. Buka file `AceFlash-v1.5.0.apk` di HP Android dan izinkan pemasangan dari sumber tidak dikenal jika diminta.
3. Jalankan **AceFlash**, izinkan akses Bluetooth (dan Mikrofon hanya jika ingin memakai pemicu tepuk tangan). Aplikasi tidak meminta izin internet sama sekali.

---

## Fitur Utama

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Sinkronisasi Tombol Fisik Kamera</h3>
      Tekan tombol shutter langsung di <strong>Insta360 Ace Pro 2</strong>, dan LED HP otomatis berkilat tajam (default <code>240 ms</code>) lalu padam tepat setelah eksposur selesai, tanpa menahan lampu menyala selama kamera menyimpan file foto.
    </td>
    <td width="50%" valign="top">
      <h3>3 Mode Operasi Studio</h3>
      <strong>Foto</strong> untuk kilat blip singkat yang tajam, <strong>Video</strong> untuk lampu fill-light otomatis mengikuti tombol Rekam/Stop kamera, dan <strong>Otomatis</strong> untuk membedakan status Foto vs Video secara real-time.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Menu Template Kondisi (Baru di v1.5)</h3>
      Simpan kombinasi setelan aktif (gaya kilat, durasi blip, urutan sync, jeda <code>ms</code>, kecerahan, softbox layar, protokol BLE) ke dalam template pribadi (<code>Malam</code>, <code>Indoor</code>, <code>Outdoor</code>, <code>Video</code>, <code>Kreatif</code>) plus 4 preset bawaan siap pakai dalam 1 ketuk.
    </td>
    <td width="50%" valign="top">
      <h3>Simpan Permanen &amp; Reset Default (Baru di v1.5)</h3>
      Kalibrasi <code>Shutter Dulu / Flash Dulu</code>, jeda <code>ms</code>, durasi, kekuatan cahaya, dan protokol BLE tersimpan permanen tanpa berubah saat berpindah menu. Tombol <strong>Reset Default</strong> mengembalikan setelan aktif dengan aman tanpa menghapus template buatanmu.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Kontrol Optik &amp; Softbox Layar</h3>
      Vernier ruler presisi (<code>30 ms</code> sampai <code>1200 ms</code>), 10-Cell Xenon Power Matrix (<code>10%</code> sampai <code>100%</code> di Android 13+, fallback On/Off otomatis di HP lain), dan <strong>Layar Bantu</strong> (<code>Putih 5600K</code> / <code>Hangat 3200K</code>) yang menyala serempak bersama LED.
    </td>
    <td width="50%" valign="top">
      <h3>Pemicu Hands-Free &amp; OLED Standby</h3>
      Mendukung pemicu tombol Volume HP, remote shutter Bluetooth, sensor tepuk tangan/suara, dan auto interval. Dilengkapi <strong>Mode Standby OLED</strong> hemat baterai dengan Foreground Service agar koneksi BLE tetap hidup saat layar gelap.
    </td>
  </tr>
</table>

---

## 6 Gaya Kilat Studio

<div align="center">

| <img src="app/src/main/res/drawable-nodpi/img_hero_snap.webp" width="240" alt="Kilat Cepat" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_ttl.webp" width="240" alt="Double TTL" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_redeye.webp" width="240" alt="Anti Red-Eye" /> |
| :---: | :---: | :---: |
| **Kilat Cepat** (`240 ms`)<br /><sub>1x kilat tajam, pas untuk street &amp; harian</sub> | **Double TTL** (`260 ms`)<br /><sub>Pre-flash metering + kilat utama penuh</sub> | **Anti Red-Eye** (`280 ms`)<br /><sub>3x pre-blip lembut anti mata merah</sub> |
| <img src="app/src/main/res/drawable-nodpi/img_hero_strobe.webp" width="240" alt="Strobe FX" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_fade.webp" width="240" alt="Redup Halus" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_night.webp" width="240" alt="Malam dan HDR" /> |
| **Strobe FX** (`120 ms`)<br /><sub>Kilat beruntun kreatif &amp; long exposure</sub> | **Redup Halus** (`360 ms`)<br /><sub>Kilat lembut dengan decay bertahap</sub> | **Malam &amp; HDR** (`700 ms`)<br /><sub>Cahaya stabil lebih lama untuk low-light</sub> |

</div>

---

## Cara Menghubungkan ke Ace Pro 2

### Jalur Utama: Direct Control (`BE80`)
1. Nyalakan **Insta360 Ace Pro 2** di layar kamera biasa dan aktifkan Bluetooth di HP.
2. Buka **AceFlash**, masuk ke tab **Kamera**, lalu ketuk **Cari Ace Pro 2**.
3. Pilih kamera yang muncul. Jika muncul dialog konfirmasi di layar Ace Pro 2, ketuk **Accept**.
4. Selesai. Tekan tombol shutter fisik di Ace Pro 2 atau tombol **Jepret + Flash** di HP untuk mulai memotret.

### Jalur Alternatif: Mode Remote GPS (`CE80` + `D0FF`)
Gunakan jalur ini jika kamera tidak muncul saat pemindaian langsung:
1. Di tab **Kamera** pada AceFlash, aktifkan **Mode Remote GPS**.
2. Di layar Ace Pro 2: geser ke bawah -> **Bluetooth Remote** -> pilih **Insta360 GPS Remote**.

---

## Sinkronisasi BLE Real-Time

Kalibrasi bawaan AceFlash (`Shutter Dulu +50 ms`, `Blip 240 ms`) disetel berdasarkan timing aktual sinyal BLE shutter Ace Pro 2:

| Waktu | Perangkat | Peristiwa |
| :--- | :--- | :--- |
| `T = 0 ms` | Insta360 Ace Pro 2 -> AceFlash | Tombol shutter fisik ditekan, sinyal BLE `BE80` diterima HP |
| `T = +50 ms` | AceFlash -> Hardware LED | LED HP (+ Layar Softbox bila aktif) menyala di tingkat `10% - 100%` |
| `T = +100 ms` | Insta360 Ace Pro 2 | Sensor kamera membuka eksposur foto saat LED sudah terang penuh |
| `T = +200 ms` | Insta360 Ace Pro 2 | Eksposur selesai, kamera mulai menyimpan hasil foto ke kartu memori |
| `T = +290 ms` | AceFlash -> Hardware LED | Durasi `240 ms` tuntas, LED langsung padam otomatis |

```text
Ace Pro 2 : [Shutter Ditekan] ----(100ms)---- [Eksposur Frame 100ms] ---- [Simpan File]
AceFlash  : [BLE RX 0ms] --(+50ms)-- [========== LED ON 240ms ==========] [LED OFF]
```

<details>
<summary><strong>Detail Teknis Protokol BLE &amp; Struktur Proyek</strong></summary>

<br />

- **Direct Control (`BE80`)**: Mendukung 3 wire format (`Header16`, `Net/X5` dengan sync/keepalive, dan `Go2/FF` + CRC16/Modbus), otorisasi `0x27` / `0x56`, serta polling status `0x0F` cepat (`200 ms`) dengan korelasi sequence dan penanganan proto3 empty-payload (`IDLE`).
- **GPS Remote Server (`CE80` + `D0FF`)**: GATT Peripheral Server bawaan Android untuk emulasi `Insta360 GPS Remote` tanpa dependensi cloud.
- **Diagnostik**: Tersedia **BLE Packet Inspector** di *Pengaturan Lanjutan* untuk memantau log TX/RX hex dan menguji perintah kamera secara langsung.

```text
app/src/main/java/com/aceflash/app/
|-- MainActivity.kt               # UI Deck, Tab Template, Kamera, Pengaturan Lanjutan, Modal Obsidian
|-- ble/
|   |-- Insta360Protocol.kt       # Codec paket BLE BE80 & CE80 (Header16, Net/X5, Go2/FF)
|   |-- Insta360BleClient.kt      # BLE Central client, scan, auth, & fast status polling
|   |-- Insta360RemoteServer.kt   # BLE Peripheral GATT server (GPS Remote fallback)
|   `-- BlePacketLog.kt           # Ring buffer log diagnostik TX/RX
|-- flash/
|   |-- FlashModels.kt            # 6 gaya kilat, mode operasi, sync order, & deskripsi timeline
|   `-- FlashController.kt        # Kontrol LED CameraManager (multi-level Android 13+) & timing engine
|-- service/
|   |-- AceFlashCoordinator.kt    # Orkestrator state, persistensi SharedPreferences, & manajemen template
|   |-- FlashTemplateStore.kt     # Penyimpanan JSON template pribadi & 4 preset bawaan
|   `-- FlashAutomationService.kt # Foreground service agar BLE & trigger tetap aktif saat layar redup
|-- trigger/
|   `-- ClapVoiceTrigger.kt       # Detektor transient spike 16 kHz untuk pemicu tepuk tangan/suara
`-- ui/
    |-- OpticalVernierSliderView.kt
    |-- PowerMatrixBarView.kt
    `-- SignalBarsView.kt
```

</details>

---

## Build dari Source

Prasyarat: **JDK 17**, **Android SDK 35**, dan **Gradle 8.9**.

```powershell
git clone https://github.com/be-yourself-never-surrender/AceFlash.git
cd AceFlash
gradle testDebugUnitTest assembleDebug
```

Hasil build berada di `app/build/outputs/apk/debug/app-debug.apk`.

<details>
<summary><strong>Catatan Rilis v1.5.0</strong></summary>

<br />

- Menambahkan **Tab Template** untuk menyimpan, menerapkan dalam 1 ketuk, dan menghapus template setelan berdasarkan kondisi pemotretan, lengkap dengan 4 template bawaan.
- Menambahkan tombol **Simpan Setelan** dan **Reset Default** dengan dialog konfirmasi kustom bertema Obsidian.
- Memperbaiki persistensi kalibrasi (`Shutter Dulu / Flash Dulu`, jeda `ms`, durasi blip, kecerahan, dan protokol BLE) agar tidak kembali ke default saat berpindah menu atau mengganti gaya kilat.
- Memastikan seluruh 6 gaya kilat dan mode pemicu tombol fisik kamera mematuhi `syncOrder` dan `syncOffsetMs`.
- Menambahkan unit test untuk template kondisi dan timeline kalibrasi (`15/15` test lulus).

</details>

---

<div align="center">
  <sub>Dibuat untuk pengguna <strong>Insta360 Ace Pro 2</strong> &middot; 100% Offline &middot; Tanpa iklan &middot; Tanpa pelacakan</sub>
</div>
