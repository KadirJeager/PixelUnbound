# Pixel Unbound — Installation & Usage Guide

**[English](GUIDE.md) | [Türkçe](GUIDE.tr.md)** | [Back to README](README.md)

This guide walks you through installing, configuring, and using every section of **Pixel Unbound** alongside official **Public Compute Services (PCS)**.

---

## Table of Contents

1. [Before You Start (Requirements)](#1-before-you-start-requirements)
2. [Step-by-Step Installation](#2-step-by-step-installation)
3. [First-Time Setup Inside Pixel Unbound](#3-first-time-setup-inside-pixel-unbound)
4. [Feature-by-Feature Usage Guide](#4-feature-by-feature-usage-guide)
   - [4.1 Official PCS Status & Mirroring](#41-official-pcs-status--mirroring)
   - [4.2 Phone & Call Assist](#42-phone--call-assist)
   - [4.3 Building Local Voice Packs](#43-building-local-voice-packs)
   - [4.4 Pixel Recorder](#44-pixel-recorder)
   - [4.5 AI & System Apps](#45-ai--system-apps)
   - [4.6 On-Device Translation & Diagnostics](#46-on-device-translation--diagnostics)
5. [Updating & Uninstalling](#5-updating--uninstalling)
6. [Troubleshooting](#6-troubleshooting)

---

## 1. Before You Start (Requirements)

Make sure your device meets all of the following before installing:

- **Device & OS:** Rooted Google Pixel (`arm64-v8a`) running **Android 14 (API 34) or higher**.
- **Root Manager:** **Magisk** or **KernelSU** (Pixel Unbound requires root access for PCS mirroring, voice pack generation, Pixel Recorder flags, and one-tap app restarts).
- **Xposed Framework:** **LSPosed** or **Vector** (Xposed API >= 90).
- **Official PCS:** [Public Compute Services (PCS)](https://github.com/KieronQuinn/PublicComputeServices/releases) installed and configured with a manifest repository.
- **Speech & TTS Packs (for non-English languages):**
  - Install a voice for your phone's language under **Android Settings → System → Languages → Text-to-speech output** (Google Speech Services) so local voice packs can be synthesized.
  - Download the offline speech recognition pack for your language if prompted by Google Speech Services (used by Pixel Recorder, Scam Detection, and Hold for Me).

---

## 2. Step-by-Step Installation

### Step 1: Install & Configure Official PCS First

Pixel Unbound is a **companion module**, not a replacement for PCS. Official PCS handles manifest downloads and base proxies.

1. Download and install the latest APK from [Official PCS Releases](https://github.com/KieronQuinn/PublicComputeServices/releases).
2. Enable **Public Compute Services** in **LSPosed / Vector** and enable its required scopes (including **Google Phone**, **Speech Services**, **Pixel Screenshots**, and **AICore**).
3. Reboot your phone.
4. Open **Public Compute Services**, configure a **Manifest Repository** (see the [official PCS XDA thread](https://kieronquinn.co.uk/redirect/pcs/xda)), select your Device Configuration if needed, and let manifests sync.

### Step 2: Install Pixel Unbound

1. Download `PixelUnbound-v1.0.0.apk` (or the latest release) from the [Releases](../../releases) page.
2. Install the APK on your Pixel.

### Step 3: Enable Pixel Unbound in LSPosed / Vector

Open **LSPosed** or **Vector**, enable **Pixel Unbound**, and confirm that **all 10 targets below** are checked in the module scope:

| Target Package | Purpose |
|---|---|
| `android` (System Framework) | Built-in association bridge for Notification Organizer and persistent 6 GHz Wi-Fi / Hotspot country code override |
| `com.google.android.dialer` | Call Screen, Hold for Me, Direct My Call, Take a Message, Scam Detection, Call Notes, UI localization |
| `com.google.android.as` | Notification Organizer, Gemini Daily Brief, Voice Translate locale lists |
| `com.google.android.aicore` | Call Notes & Pixel Recorder AI summary language adaptation |
| `com.google.android.apps.pixel.agent` | Pixel Screenshots supported languages & OCR |
| `com.google.android.apps.weather` | Pixel Weather on-device AI forecast summary |
| `com.google.android.apps.pixel.aurelius` | Pixel Journal AI writing tools |
| `com.google.android.apps.safetyhub` | Personal Safety Car Crash Detection language & country |
| `com.google.android.apps.pixel.health` | Pixel Thermometer Body Temperature Sensor (BTS) country unlock |
| `com.google.android.tts` | SODA language pack hooks for Pixel Recorder |

> **IMPORTANT — Do NOT add Pixel Recorder to LSPosed/Vector scope!**
> Never select `com.google.android.apps.recorder` in LSPosed or Vector. Pixel Recorder uses `libpairipcore.so` integrity checks and will immediately crash if injected with Xposed. Pixel Unbound configures Recorder externally via root and `com.google.android.tts`.

### Step 4: Reboot Your Device

Reboot once so the `android` System Framework hook and all app hooks load cleanly.

---

## 3. First-Time Setup Inside Pixel Unbound

Open **Pixel Unbound** after rebooting and follow this checklist from top to bottom:

1. **Grant Root Access:** Approve the Magisk / KernelSU superuser prompt when Pixel Unbound launches.
2. **Check `Module Status`:**
   - **Xposed Engine:** should show **Active**.
   - **Root Access:** should show **Granted**.
3. **Check `Official PCS Status`:**
   - **Installed version** (e.g., `v1.0.6`) should appear.
   - **Manifest Repository:** should show your configured repository (not *Not configured*).
   - **Background Proxies:** verify **Phone**, **Speech Services**, and **Screenshots** are **On** as needed.
   - **Synced Phone Manifests:** shows how many of the 5 Phone manifests (`Call Screen URL`, `Call Screen Audio`, `Hold for Me`, `Direct My Call`, `Take a Message`) are synced.
   - Use **Open Official PCS** if you need to open PCS directly.
4. **Download the ML Kit Translation Model (non-English phones):**
   - Scroll to **On-Device Translation & Diagnostics → ML Kit Translation Model**.
   - Tap **Download Model**. This runs completely on-device and is required for **Call Notes → Translate Suggested Tasks** and **Notification Organizer**.
   - *(If your phone language is English, no translation model is needed.)*
5. **Enable Your Desired Features & Restart Google Phone:**
   - Whenever you change Phone & Call Assist settings, a banner appears at the top of the section. Tap **Restart Phone App** so Google Phone loads the updated rules immediately.

---

## 4. Feature-by-Feature Usage Guide

### 4.1 Official PCS Status & Mirroring

Each Phone feature card includes an **Official PCS: \<Feature\>** toggle mirrored two-way with official PCS:

- Turning a feature on or off in **Pixel Unbound** updates official PCS directly (and vice versa).
- Background proxies (**Phone**, **Speech Services**, **Screenshots**) can also be toggled directly from the **Official PCS Status** card.
- Tap the top-right **Refresh status** icon anytime after changing settings in official PCS.

### 4.2 Phone & Call Assist

#### Call Screen
1. Enable **Official PCS: Call Screen**.
2. Choose **Call Screen Mode**:
   - **Classic Duplex** — classic scripted Call Screen responses.
   - **Google Phone Default** — leaves Google Phone's native selection untouched.
   - **Agentic with AICore** — enables Gemini/AICore contextual Call Screen on supported Pixels.
3. Enable **Call Screen in Phone Language** to speak in your phone's language using a locally built voice pack.
4. Build the **Call Screen Voice Pack** (see [Section 4.3](#43-building-local-voice-packs)).
5. Tap **Restart Phone App**, then open **Google Phone → Settings → Call Screen** to verify Call Screen is active.

#### Hold for Me
1. Enable **Official PCS: Hold for Me**.
2. Enable **Hold for Me in Phone Language** to transcribe hold audio and speak to representatives in your phone's language.
3. Build or record the **Hold for Me Voice** (see [Section 4.3](#43-building-local-voice-packs)).
4. Optional: enable **Offer Hold for Me on Every Number** so the Hold for Me button appears on any call in your SIM country, not only Google's listed toll-free businesses.

#### Direct My Call
1. Enable **Official PCS: Direct My Call**.
2. Enable **Direct My Call in Phone Language** to parse automated IVR menus in your phone's language.
3. Optional: enable **Offer Direct My Call on Every Number** for all numbers in your SIM country.
4. Optional: enable **Download Models on Mobile Data** if you want Direct My Call model packs to download without waiting for Wi-Fi.

#### Take a Message
1. Enable **Official PCS: Take a Message**.
2. Enable **Take a Message in Phone Language** to greet missed callers and record messages in your phone's language.
3. Build the **Take a Message Voice Pack** (see [Section 4.3](#43-building-local-voice-packs)).

#### Scam Detection
1. Enable **Official PCS: Scam Detection**.
2. Choose **Country Policy**:
   - **Allow all countries** — unlocks Scam Detection regardless of SIM/network country.
   - **Google Phone Default** — keeps Google Phone's default country checks.
   - **Allow only selected country** — restricts Scam Detection to a specific two-letter ISO country code (tap **Choose Country** or enter e.g. `TR`, `US`).
3. Enable **Listen in Phone Language** to run Scam Detection's on-device speech recognition in your phone's language.

#### Call Notes
1. Enable **Official PCS: Call Notes**.
2. Enable **Call Notes Mode Fix** (recommended on Google Phone 242+ so AI summaries stay enabled).
3. Enable **Summarize in Call Language** so AICore summarizes calls in the spoken language instead of forcing English.
4. Enable **Translate Suggested Tasks** to translate English suggested reminders/calendar tasks into your phone's language using the on-device ML Kit model.

#### General & Extra Gates
- **Call Recording Beep Option:** Unlocks the "Play audio tone instead of disclaimer" setting in **Google Phone → Settings → Call Recording** in every country.
- **Unsupported Country Disclaimer Fallback:** Allows Call Notes, Call Recording, and Take a Message to start in countries without official Google disclaimer audio.
- **Translate Phone English Strings:** Translates English-only Call Assist screens (Call Screen, Direct My Call, Hold for Me, spam screens) into your phone's language (bundled for Turkish `tr`).
- **Extra Feature Gates:** Enables remaining Dialer feature gates for Live Translate, Call Reason, and Calling Card storage.

> **Always tap `Restart Phone App`** after changing any setting in **Phone & Call Assist**.

---

### 4.3 Building Local Voice Packs

Voice packs for **Call Screen**, **Hold for Me**, and **Take a Message** are synthesized **100% locally on your device** using Android's Text-to-Speech engine — no external audio downloads are required.

1. First, keep the feature enabled in **Google Phone** while on **Wi-Fi** so Google Phone downloads its English base files.
2. In Pixel Unbound, check the voice pack row under **Call Screen**, **Hold for Me**, or **Take a Message**:
   - **Google Phone has not downloaded the English base files yet:** Wait on Wi-Fi with the feature turned on in Google Phone, then tap **Check Again**.
   - **Install a \<language\> voice in Android text-to-speech settings:** Install your language's voice under Android TTS settings, then tap **Check Again**.
   - **Ready to synthesize:** Tap **Build Voice Pack** (or **Record Voice** for Hold for Me) and wait until progress reaches completion.
   - **Outdated:** Tap **Rebuild** after Google Phone updates its base pack.
3. Tap **Restart Phone App** once the status shows **Ready**.

*(Note: Bundled prompt translations currently ship for **Turkish (`tr`)**.)*

---

### 4.4 Pixel Recorder

Pixel Unbound unlocks Pixel Recorder features **without hooking `com.google.android.apps.recorder`** directly:

- **Live Transcription:** Enables on-device live transcription in your phone's language (verified with Turkish `tr-TR`).
- **AI Summary:** Configures Pixel Recorder and AICore together to summarize recordings in your phone's language.
- **Clear Voice:** Enables hardware-assisted background noise reduction flags on supported Pixels.
- **Speaker Labels *(Experimental)*:** Enables diarization flags and hooks. Currently under active debugging for non-`en-US` languages due to a native SODA `en-us` filter.

After toggling Pixel Recorder options, force-stop and reopen **Pixel Recorder** (and **Google Speech Services** if changing transcription settings) to apply the updated flags.

---

### 4.5 AI & System Apps

- **Notification Organizer:** Unlocks Notification Organizer in Android System Intelligence (`com.google.android.as`) and translates incoming non-English notifications on-device via ML Kit before classification.
  - *Requires:* `android` and `com.google.android.as` in LSPosed/Vector scope, **ML Kit Translation Model** downloaded, and a reboot after first enabling.
- **Gemini Daily Brief:** Enables the Gemini Daily Brief card in At a Glance.
- **Voice Translate:** Adds your phone's language to Android System Intelligence's call interpreter source/target lists.
  - *Limitation:* Real-time speech-to-speech Nautilus models (~710 MB per language pair) are proprietary Google binaries; languages without official Google models (such as Turkish) cannot be synthesized locally.
- **Pixel Screenshots:** Adds your phone's language to supported locale and OCR language lists.
- **Pixel Weather AI Summary:** Displays on-device AI forecast summaries in your phone's language.
- **Pixel Journal AI:** Enables writing suggestions, reflections, and feedback in your phone's language.
- **Car Crash Detection:** Adds your phone's language and SIM/network country to Personal Safety's car crash detection allowlists.
- **Pixel Thermometer Body Temperature:** Unlocks Body Temperature Sensor (BTS) measurement in Pixel Thermometer (`com.google.android.apps.pixel.health`) in every country. Immediately updates `thermometer.xml` and enables `BTSActivity` via root, while `ThermometerHooks` keeps it active across app updates and SIM changes.
- **6 GHz Wi-Fi & Hotspot:** Overrides the Wi-Fi regulatory country code (default **`DE`**, customizable with the built-in country picker) to unlock 6 GHz Wi-Fi and 6 GHz Hotspot channels in countries where the firmware disables 6 GHz (such as `TR`). Applies immediately via `cmd wifi force-country-code`, and persists across reboots and SIM updates through `WifiSixGhzHooks` inside `android` (`system_server`).

After changing a toggle here, force-stop and reopen the corresponding Google app (or reboot for **Notification Organizer**).

---

### 4.6 On-Device Translation & Diagnostics

- **ML Kit Translation Model:** Displays whether the on-device translation model for your current system language is downloaded and ready. Tap **Download Model** to fetch it in the background.
- **Verbose Xposed Debug Logging:** Enable only when diagnosing an issue or preparing a bug report. Detailed logs are written to LSPosed/Vector module logs (`XposedBridge.log`). Keep this **Off** during normal daily use.

---

## 5. Updating & Uninstalling

### Updating
1. Download and install the newer `PixelUnbound` APK directly over the existing installation (your settings are preserved).
2. Reboot your device (or force-stop the hooked target apps) so the updated hooks load cleanly.
3. If Google Phone updated its voice base files, tap **Rebuild** on any outdated voice pack.

### Uninstalling
1. Disable **Pixel Unbound** in **LSPosed / Vector** (optional: turn off Recorder toggles first if you want default Phenotype state restored).
2. Uninstall **Pixel Unbound** like any normal Android app.
3. Reboot your device. Official PCS and Google apps remain untouched.

---

## 6. Troubleshooting

| Symptom | Likely Cause | Solution |
|---|---|---|
| **Xposed Engine shows `Inactive`** | Module disabled or scope incomplete | Enable Pixel Unbound in LSPosed/Vector, verify all **10 targets** are selected, and reboot. |
| **Root Access shows `Missing`** | Superuser denied or not prompted | Open Magisk / KernelSU, grant superuser permission to Pixel Unbound, then tap **Refresh status**. |
| **Pixel Recorder crashes on launch** | `com.google.android.apps.recorder` was added to LSPosed/Vector scope | **Remove `com.google.android.apps.recorder`** from LSPosed/Vector scope immediately and reopen Recorder. |
| **`Manifest Repository: Not configured`** or **`0 / 5 synced`** | Official PCS not configured yet | Tap **Open Official PCS**, configure a manifest repository, enable PCS scopes, sync manifests, and return to Pixel Unbound. |
| **`PCS Phone proxy is off`** | Phone proxy disabled or Phone not in PCS scope | Toggle **Phone** proxy On in the **Official PCS Status** card (or inside Official PCS), verify Google Phone is in PCS's Xposed scope, and restart Google Phone. |
| **Voice pack says "English base files not downloaded yet"** | Google Phone hasn't finished downloading base assets | Keep the feature turned on inside Google Phone while connected to **Wi-Fi**, wait a few minutes, then tap **Check Again**. |
| **Call Screen / Take a Message still speaks English** | Voice pack not built or Google Phone not restarted | Ensure **\<Feature\> in Phone Language** is **On**, the voice pack status shows **Ready**, and tap **Restart Phone App**. |
| **Notification Organizer doesn't classify non-English notifications** | ML Kit model not downloaded or `android` hook not active | Download **ML Kit Translation Model**, confirm `android` and `com.google.android.as` are in LSPosed/Vector scope, and **reboot**. |
| **Phone settings changed but nothing happened** | Google Phone is still running with old hook state | Tap **Restart Phone App** inside Pixel Unbound. |
| **Need to report a bug** | — | Enable **Verbose Xposed Debug Logging**, reproduce the issue, export logs from LSPosed/Vector, and open an issue on [GitHub Issues](../../issues) with your Pixel model, Android version, PCS version, and target app version. |
