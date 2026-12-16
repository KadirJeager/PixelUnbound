# Pixel Unbound

**[English](README.md) | [Türkçe](README.tr.md)** · **[Installation & Usage Guide (EN)](GUIDE.md) | [Kurulum ve Kullanım Kılavuzu (TR)](GUIDE.tr.md)**

An independent Xposed/LSPosed module that works **alongside** official [Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices) to unlock Pixel AI, Call Assist, and Pixel Recorder features in your phone's language and in every country.

> **Companion module, not a fork:** Official PCS stays untouched as the manifest downloader and base proxy provider. Pixel Unbound adds the language/country upper layer, local on-device TTS voice packs, Pixel Recorder support, and extra Pixel AI apps in a single Material 3 APK (with full **English** and **Turkish** UI).

---

## Features

### Official PCS Integration
- **Status Dashboard:** Displays Xposed activation, root access, installed PCS version, manifest repository status, and synced Phone manifests.
- **Two-Way Feature & Proxy Mirror:** Toggle PCS Phone features and background proxies (`Phone`, `Speech Services`, `Screenshots`) directly from Pixel Unbound or official PCS with automatic synchronization.

### Google Phone & Call Assist (`com.google.android.dialer`)
- **Call Screen:** Choose between Classic Duplex, Google Phone Default, and Agentic (AICore) modes; build locally synthesized TTS voice packs in your phone's language.
- **Hold for Me:** Local speech prompts in your phone's language and optional allowlist for every number in your SIM country.
- **Direct My Call:** Phone-language automated menu parsing, every-number allowlist, and metered mobile-data model downloads.
- **Take a Message:** Locally synthesized greeting and message voice packs in your phone's language.
- **Scam Detection:** Country policy (`Allow all countries`, `Allow only selected country`, or default) and phone-language on-device speech recognition.
- **Call Notes:** Dialer 242+ mode fix, spoken-language summarization via AICore base model, and on-device ML Kit translation for Suggested Tasks.
- **General & Localization:** Call Recording beep option in every country, unsupported-country disclaimer fallback, localization of English-only Phone UI screens, extra feature gates, and persistent DexKit disk caching for fast cold starts.

### Pixel Recorder (`com.google.android.apps.recorder` + `com.google.android.tts`)
- **Zero Xposed injection into Recorder:** Avoids `libpairipcore.so` integrity crashes by patching GMS Phenotype v2 flags and hooking SODA language pack descriptors in Google Speech Services (`com.google.android.tts`).
- **Live Transcription:** Unlocks on-device transcription in your phone's language (verified with Turkish `tr-TR`).
- **AI Summary:** Coordinates Recorder flags and AICore summarization feature rewriting for the phone's language.
- **Clear Voice:** Enables hardware-assisted voice enhancement flags.
- **Speaker Labels *(Experimental)*:** Diarization flags and shadow language-pack hooks are implemented, but non-`en-US` speaker labeling is still under active debugging due to a native SODA `en-us` locale filter.

### AI & System Apps
- **Notification Organizer (`com.google.android.as` + `android`):** Unlocks Notification Organizer in Android System Intelligence and translates incoming notifications on-device via ML Kit using a built-in `system_server` association hook (no separate Magisk module required).
- **Gemini Daily Brief:** Enables Gemini Daily Brief in At a Glance via Android System Intelligence.
- **Pixel Screenshots (`com.google.android.apps.pixel.agent`):** Adds your phone's language to supported locale and OCR language lists.
- **Pixel Weather AI Summary (`com.google.android.apps.weather`):** Shows on-device AI forecast summaries in your phone's language.
- **Pixel Journal AI (`com.google.android.apps.pixel.aurelius`):** Enables writing suggestions, reflections, and feedback in your phone's language.
- **Car Crash Detection (`com.google.android.apps.safetyhub`):** Adds your phone's language and SIM/network country to Personal Safety car crash detection.
- **Pixel Thermometer Body Temperature (`com.google.android.apps.pixel.health`):** Unlocks Body Temperature Sensor (BTS) measurement in every country via framework hooks and automatic `BTSActivity` activation.
- **6 GHz Wi-Fi & Hotspot (`android`):** Overrides `WifiCountryCode` inside `system_server` (default `DE`, configurable in-app) and applies immediately via root so 6 GHz Wi-Fi and 6 GHz Hotspot channels remain unlocked across reboots, SIM updates, and Wi-Fi toggles.

---

## Known Limitations & Current Status

- **Device Testing:** Primarily developed and tested on **Pixel 10 Pro (Android 16)** with Vector/LSPosed and official PCS `v1.0.6`. Core UI, PCS mirroring, Dialer cold-start caching, and Recorder Live Transcription (Turkish) have been verified on-device; several other modules are unit-tested and awaiting broader real-device acceptance testing.
- **Recorder Speaker Labels (Non-English):** Currently experimental / not yet producing labels for Turkish (`tr-TR`) due to native SODA diarization filtering.
- **Voice Translate (Nautilus) in Unsupported Languages:** Pixel 10's real-time speech-to-speech Voice Translate requires Google's proprietary ~710 MB per-language-pair VoiceLM/SoundStream models. Languages without official Google models (such as Turkish) cannot be synthesized locally.
- **Built-in Voice Pack & String Assets:** Dynamic language hooks adapt to any active `Locale.getDefault()`, while bundled prompt/UI localization assets currently ship for **Turkish (`tr`)**. Pull requests adding more languages under `app/src/main/assets/` and `app/src/main/res/values-*/` are very welcome.

---

## Requirements

- Rooted Google Pixel device running **Android 14 (API 34) or higher** (`arm64-v8a`)
- **Magisk** or **KernelSU** with root access granted to Pixel Unbound
- **LSPosed** or **Vector** (Xposed API >= 90)
- Official **[Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices)** installed and configured with a manifest repository

---

## Installation

> For the complete step-by-step setup, feature-by-feature walkthrough, voice pack building, and troubleshooting, see the **[Installation & Usage Guide](GUIDE.md)** ([Türkçe Kılavuz](GUIDE.tr.md)).

1. Install and configure official **Public Compute Services (PCS)**.
2. Download the latest `PixelUnbound` APK from **[Releases](../../releases)** and install it.
3. Open **LSPosed / Vector**, enable **Pixel Unbound**, and verify its scope includes these **10 targets**:
   - `android` (System Framework)
   - `com.google.android.dialer`
   - `com.google.android.as`
   - `com.google.android.aicore`
   - `com.google.android.apps.pixel.agent`
   - `com.google.android.apps.weather`
   - `com.google.android.apps.pixel.aurelius`
   - `com.google.android.apps.safetyhub`
   - `com.google.android.apps.pixel.health`
   - `com.google.android.tts`
   > **Important:** Do **not** add `com.google.android.apps.recorder` to LSPosed/Vector scope — Pixel Recorder's `libpairipcore.so` crashes on Xposed injection. Pixel Unbound handles Recorder externally via root + `com.google.android.tts`.
4. Reboot your device so the `android` framework hook takes effect.
5. Open **Pixel Unbound**, grant root access, verify PCS status, download the on-device ML Kit translation model if needed, and build voice packs for Call Screen / Hold for Me / Take a Message.

---

## Building from Source

### Prerequisites
- **JDK 21**
- **Android SDK** with `compileSdk = 36` (`platforms;android-36`, `build-tools;36.0.0`)

### Commands
```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build minified release APK
./gradlew assembleRelease
```

To sign release builds with your own keystore, add the following to `local.properties` (git-ignored):
```properties
storeFile=/path/to/release.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

---

## Credits & Disclaimer

- Thanks to [Kieron Quinn](https://github.com/KieronQuinn) for **[Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices)**, which Pixel Unbound is designed to complement without modification.
- Built with [DexKit](https://github.com/LuckyPray/DexKit), [libsu](https://github.com/topjohnwu/libsu), [Koin](https://insert-koin.io/), Jetpack Compose Material 3, and Google ML Kit.
- This project is not affiliated with, endorsed by, or sponsored by Google LLC. Pixel, Android, and Google Play are trademarks of Google LLC.

## License

Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
