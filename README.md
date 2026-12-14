<div align="center">

<br />

<img src="app/src/main/res/drawable-nodpi/img_fresnel_emitter.webp" alt="AceFlash Optical Xenon Emitter" width="128" />

<h1>AceFlash</h1>

<p>
  <strong>Wireless Automated Photo Flash &amp; Video Fill-Light for Insta360 Ace Pro 2</strong><br />
  Turn any spare Android phone into a precision BLE wireless camera flash and studio fill-light. Lightweight, fast, and 100% offline.
</p>

<br />

<p>
  <a href="https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.5.apk">
    <img src="https://img.shields.io/badge/DOWNLOAD_APK-v1.5.5_(6.3_MB)-F5A524?style=for-the-badge&logo=android&logoColor=0B0803" alt="Download AceFlash v1.5.5 APK" />
  </a>
  &nbsp;
  <a href="https://github.com/be-yourself-never-surrender/AceFlash/releases/latest">
    <img src="https://img.shields.io/badge/GITHUB_RELEASES-v1.5.5-22D39B?style=for-the-badge&logo=github&logoColor=041610" alt="GitHub Releases v1.5.5" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Version-1.5.5-18191E?style=flat-square&labelColor=090A0D" alt="Version 1.5.5" />
  <img src="https://img.shields.io/badge/Android-8.0%2B_(API_26)-18191E?style=flat-square&labelColor=090A0D" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Offline-100%25_(No_Internet_Permission)-18191E?style=flat-square&labelColor=090A0D" alt="100% Offline" />
  <img src="https://img.shields.io/badge/Languages-English_(Default)_%2B_Indonesia-18191E?style=flat-square&labelColor=090A0D" alt="English and Indonesian" />
  <img src="https://img.shields.io/badge/BLE-BE80_%2B_CE80-18191E?style=flat-square&labelColor=090A0D" alt="Insta360 BLE" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-18191E?style=flat-square&labelColor=090A0D" alt="MIT License" /></a>
</p>

<p>
  <a href="#download--install">Download</a> &nbsp;&middot;&nbsp;
  <a href="#key-features">Features</a> &nbsp;&middot;&nbsp;
  <a href="#6-studio-flash-styles">Flash Styles</a> &nbsp;&middot;&nbsp;
  <a href="#connecting-to-ace-pro-2">Quick Setup</a> &nbsp;&middot;&nbsp;
  <a href="#real-time-ble-sync-timing">BLE Timing</a> &nbsp;&middot;&nbsp;
  <a href="#build-from-source">Build</a>
</p>

</div>

---

## Download & Install

| Package | Version | Size | Compatibility | Direct Download |
| :--- | :--- | :--- | :--- | :--- |
| `AceFlash-v1.5.5.apk` | **v1.5.5** | `6.3 MB` | Android 8.0+ on any brand (multi-level LED brightness on Android 13+) | [**Download APK**](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.5.apk) |

1. Click **[DOWNLOAD APK v1.5.5](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest/download/AceFlash-v1.5.5.apk)** above (or visit [Releases](https://github.com/be-yourself-never-surrender/AceFlash/releases/latest)).
2. Open `AceFlash-v1.5.5.apk` on your Android phone and allow installing from unknown sources if prompted.
3. Launch **AceFlash** and grant Bluetooth permission (Microphone permission is only requested if you enable Clap / Voice trigger). The app requests **zero internet permissions**.

---

## Key Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Physical Camera Shutter Sync</h3>
      Press the physical shutter button directly on your <strong>Insta360 Ace Pro 2</strong> and your phone LED fires a crisp timed flash blip (default <code>240 ms</code>), turning off automatically once exposure finishes instead of staying lit while saving 37MP photos.
    </td>
    <td width="50%" valign="top">
      <h3>3 Studio Operating Modes</h3>
      <strong>Photo</strong> for sharp flash blips, <strong>Video</strong> for continuous fill-light that toggles automatically with camera Record/Stop, and <strong>Auto</strong> to distinguish Photo vs. Video states directly from camera telemetry.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Condition Templates</h3>
      Save your exact flash configuration (style, blip duration, sync order, offset, power, softbox bounce, BLE protocol) into named templates (<code>Night</code>, <code>Indoor</code>, <code>Outdoor</code>, <code>Video</code>, <code>Creative</code>) with 1-tap recall, plus 4 curated built-in presets.
    </td>
    <td width="50%" valign="top">
      <h3>Persistent Calibration &amp; Safe Reset</h3>
      <code>Shutter First / Flash First</code>, millisecond sync offset, blip duration, output power, and BLE wire protocol persist permanently across tabs and restarts. <strong>Reset Default</strong> restores factory flash parameters without deleting your saved templates.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Precision Light &amp; Screen Softbox</h3>
      Calibrated Vernier duration slider (<code>30 ms</code> to <code>1200 ms</code>), 10-Cell Xenon Power Matrix (<code>10%</code> to <code>100%</code> on Android 13+, automatic On/Off fallback on older phones), and <strong>Screen Softbox</strong> (<code>5600K White</code> / <code>3200K Warm</code>) synced with the LED.
    </td>
    <td width="50%" valign="top">
      <h3>English Default + In-App Language Switcher</h3>
      Launches in <strong>English</strong> by default on any device, with instant switching between <strong>English</strong> and <strong>Bahasa Indonesia</strong> inside <em>Advanced Settings</em> without losing settings or templates. Includes OLED dark standby and Foreground Service persistence.
    </td>
  </tr>
</table>

---

## 6 Studio Flash Styles

<div align="center">

| <img src="app/src/main/res/drawable-nodpi/img_hero_snap.webp" width="240" alt="Quick Snap" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_ttl.webp" width="240" alt="Double TTL" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_redeye.webp" width="240" alt="Anti Red-Eye" /> |
| :---: | :---: | :---: |
| **Quick Snap** (`240 ms`)<br /><sub>Crisp single flash blip for street &amp; everyday shots</sub> | **Double TTL** (`260 ms`)<br /><sub>Metering pre-flash followed by full main flash</sub> | **Anti Red-Eye** (`280 ms`)<br /><sub>3x gentle pre-blips before main exposure</sub> |
| <img src="app/src/main/res/drawable-nodpi/img_hero_strobe.webp" width="240" alt="Strobe FX" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_fade.webp" width="240" alt="Soft Fade" /> | <img src="app/src/main/res/drawable-nodpi/img_hero_night.webp" width="240" alt="Night and HDR" /> |
| **Strobe FX** (`120 ms`)<br /><sub>Multi-burst pulses for creative long exposures</sub> | **Soft Fade** (`360 ms`)<br /><sub>Smooth step-down decay for portrait comfort</sub> | **Night &amp; HDR** (`700 ms`)<br /><sub>Extended steady hold for low-light &amp; HDR frames</sub> |

</div>

---

## Connecting to Ace Pro 2

### Primary Path: Direct BLE Control (`BE80`)
1. Power on your **Insta360 Ace Pro 2** on its normal camera screen and turn on Bluetooth on your Android phone.
2. Open **AceFlash**, switch to the **Camera** tab, and tap **Scan Ace Pro 2**.
3. Tap your camera in the nearby list. If a pairing prompt appears on the Ace Pro 2 screen, tap **Accept**.
4. Done. Press the physical shutter on your Ace Pro 2 or tap **Shutter + Flash** in AceFlash.

### Fallback Path: GPS Remote Mode (`CE80` + `D0FF`)
Use this universal fallback if direct scan does not list your camera:
1. In the **Camera** tab, tap **Enable GPS Remote Mode**.
2. On Ace Pro 2: swipe down -> **Bluetooth Remote** -> select **Insta360 GPS Remote**.

---

## Real-Time BLE Sync Timing

AceFlash defaults (`Shutter First +50 ms`, `Blip 240 ms`) are tuned against real hardware shutter timing measured on the Insta360 Ace Pro 2:

| Timestamp | Direction | Event |
| :--- | :--- | :--- |
| `T = 0 ms` | Insta360 Ace Pro 2 -> AceFlash | Physical shutter pressed; BLE `BE80` capture notification arrives on phone |
| `T = +50 ms` | AceFlash -> Phone LED | Hardware LED (+ Screen Softbox if enabled) ignites at `10% - 100%` |
| `T = +100 ms` | Insta360 Ace Pro 2 | Camera shutter opens and exposes the frame at peak LED output |
| `T = +200 ms` | Insta360 Ace Pro 2 | Frame exposure completes; camera begins saving image to microSD |
| `T = +290 ms` | AceFlash -> Phone LED | `240 ms` blip completes; LED shuts off cleanly without staying lit |

```text
Ace Pro 2 : [Shutter Pressed] ----(100ms)---- [Frame Exposure 100ms] ---- [Save File]
AceFlash  : [BLE RX 0ms] --(+50ms)-- [========= LED ON 240ms =========] [LED OFF]
```

<details>
<summary><strong>BLE Protocol Architecture &amp; Project Structure</strong></summary>

<br />

- **Direct BLE Control (`BE80`)**: Supports 3 Insta360 wire formats (`Header16`, `Net/X5` with sync/keepalive, and `Go2/FF` with CRC16/Modbus), authorization handshake (`0x27` / `0x56`), and `200 ms` fast capture-status polling (`0x0F`) with sequence correlation and proto3 empty-payload `IDLE` decoding.
- **GPS Remote Peripheral (`CE80` + `D0FF`)**: Native Android BLE GATT Server emulating `Insta360 GPS Remote` completely offline.
- **Built-in Diagnostics**: Includes a live **BLE Packet Inspector** inside *Advanced Settings* for TX/RX hex inspection and direct command testing.

```text
app/src/main/java/com/aceflash/app/
|-- AceFlashApp.kt                # App lifecycle & default English locale bootstrap
|-- MainActivity.kt               # Flash Deck, Templates, Camera Beacon, Advanced Settings & Modals
|-- ble/
|   |-- Insta360Protocol.kt       # BE80 & CE80 packet codecs (Header16, Net/X5, Go2/FF)
|   |-- Insta360BleClient.kt      # BLE Central scanner, auth, and fast status poller
|   |-- Insta360RemoteServer.kt   # BLE Peripheral GATT server (GPS Remote fallback)
|   `-- BlePacketLog.kt           # Thread-safe TX/RX diagnostic ring buffer
|-- flash/
|   |-- FlashModels.kt            # Flash styles, operating modes, sync order, AppLanguage
|   `-- FlashController.kt        # CameraManager LED controller (Android 13+ multi-level) & timing engine
|-- service/
|   |-- AceFlashCoordinator.kt    # Central state orchestrator, SharedPreferences persistence, templates
|   |-- FlashTemplateStore.kt     # JSON storage for custom templates + 4 localized built-in presets
|   `-- FlashAutomationService.kt # Foreground service keeping BLE & triggers active while dimmed
|-- trigger/
|   `-- ClapVoiceTrigger.kt       # 16 kHz PCM transient spike detector for clap/voice triggering
`-- ui/
    |-- OpticalVernierSliderView.kt
    |-- PowerMatrixBarView.kt
    `-- SignalBarsView.kt
```

</details>

---

## Build from Source

Requirements: **JDK 17**, **Android SDK 35**, and **Gradle 8.9**.

```powershell
git clone https://github.com/be-yourself-never-surrender/AceFlash.git
cd AceFlash
gradle testDebugUnitTest assembleDebug
```

The compiled debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

<details>
<summary><strong>Release Notes (v1.5.5)</strong></summary>

<br />

- **English Default + In-App Language Switcher**: App now launches in English by default across all devices, with a 1-tap `English / Indonesia` selector in *Advanced Settings* that preserves active screen state, settings, and templates.
- **Cleaner Camera Tab**: Replaced the mismatched studio camera photo with a machined BLE Optical Sync Beacon indicator (`BLE DIRECT · BE80` / `GPS REMOTE · CE80`).
- **Condition Templates & Persistent Calibration**: Includes the full v1.5 template library, permanent save/reset controls, and verified `16/16` unit test suite.

</details>

---

## License

This project is licensed under the [MIT License](LICENSE).

---

<div align="center">
  <sub>Built for <strong>Insta360 Ace Pro 2</strong> &middot; 100% Offline &middot; No Ads &middot; No Tracking</sub>
</div>
