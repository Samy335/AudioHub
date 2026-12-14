<div align="center">

<img src="docs/assets/banner.png" alt="Audio Hub — Windows PC & Android Companion Suite" width="100%" />

<br />

[![Latest Release](https://img.shields.io/github/v/release/Samy335/AudioHub?style=for-the-badge&color=3DFF7F&labelColor=070B10&logo=github)](https://github.com/Samy335/AudioHub/releases/latest)
[![CI Build](https://img.shields.io/github/actions/workflow/status/Samy335/AudioHub/build.yml?style=for-the-badge&label=CI%20BUILD&labelColor=070B10&logo=githubactions)](https://github.com/Samy335/AudioHub/actions)
[![Windows](https://img.shields.io/badge/Windows-10%20%2F%2011%20(.NET%208)-00E5FF?style=for-the-badge&labelColor=070B10&logo=windows)](windows/)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(Zero%20Deps)-FFB000?style=for-the-badge&labelColor=070B10&logo=android)](android/)
[![License](https://img.shields.io/badge/License-MIT-C084FC?style=for-the-badge&labelColor=070B10)](LICENSE)

<p>
  <strong>Turn your Windows PC and Android phone into a unified wireless audio station, per-app volume mixer, multi-app media &amp; video remote, live window viewer with touch control, Stream Deck, and Discord voice controller.</strong>
</p>

<p>
  <a href="#-highlights">Highlights</a> &nbsp;•&nbsp;
  <a href="#-downloads">Downloads</a> &nbsp;•&nbsp;
  <a href="#-quick-start">Quick Start</a> &nbsp;•&nbsp;
  <a href="#-themes--customization">Themes</a> &nbsp;•&nbsp;
  <a href="#-architecture">Architecture</a> &nbsp;•&nbsp;
  <a href="#-build-from-source">Build from Source</a> &nbsp;•&nbsp;
  <a href="docs/PROTOCOL.md">Protocol Spec</a>
</p>

</div>

---

## ✨ Highlights

### 🔊 Bi-Directional Wireless Audio
| Mode | Transport | What it does |
| :--- | :---: | :--- |
| **Phone Audio → PC Speakers** | Wi-Fi / Bluetooth | Play music, videos, or game audio from your phone directly through your PC speakers or headphones. |
| **Phone Mic → PC Microphone** | Wi-Fi + VB-CABLE | Use your phone as a wireless microphone in Discord, OBS, or Zoom (includes a **1-click VB-CABLE installer**). |
| **PC Audio → Phone** | Wi-Fi Loopback | Turn your phone into low-latency **wireless headphones** for your PC via WASAPI loopback (`BAP1`). |
| **Bluetooth A2DP Sink** | Native WinRT | Connect paired phones via Windows' built-in `AudioPlaybackConnection` with non-blocking async disconnect & clean reconnect. |

### 🎛️ Full PC Control Suite from Your Phone
- **Per-App Volume Mixer (`Mixer`)** — Master volume + individual sliders, mute buttons, and live LED level meters for every active Windows audio app (like EarTrumpet on your phone).
- **Multi-App Media Player & Video Remote (`Media`)** — Independently control every running Windows media session (Spotify, Chrome, YouTube, VLC, Netflix, Twitch, etc.) with album artwork, **10 selectable animated/minimal timeline seek bars** (Pac-Man, Ghost, Rainbow Cat, Rocket, Wave Shark, **Custom Any-Character/Emoji Runner**, Simple Pill, Liquid Glass, Waveform, Living Squiggle), quick video hotkeys (`-10s`, `F` Fullscreen, `C` Captions, `+10s`), and **app-only** volume sliders.
- **Watch Live & Touch Control (`▶ Watch Live` & `Touchpad`)** — Resume watching any PC media window right on your phone/tablet with synced PC audio (`BAV1` + `BAP1`, SD/HD/FHD, WIN/SCR switch, landscape rotate). Toggle **`TOUCH:ON`** to tap, long-press right-click, drag, or 2-finger scroll directly on the live video — or open the multi-touch **Touchpad & Keyboard Remote** from any Media card when watching on your PC monitor/TV.
- **Stream Deck (`Deck`)** — Trigger global Windows hotkeys (`SendInput`), open URLs, or launch installed PC apps scanned directly from your Start Menu—complete with **real 48×48 Windows app icons**, category filters, and a responsive 2/3/4-column grid.
- **Discord Control (`Discord`)** — Instant **Mute**, **Deafen**, and **Go Live** controls, plus optional local Discord RPC IPC integration for a live voice-channel member roster and join/leave alerts.
- **Remote Power (`Power`)** — **Lock**, **Sleep**, **Restart**, or **Shutdown** your PC remotely with confirmation dialogs and a PC-side safety switch.

### ⚡ Engineered for Efficiency & Security
- **Near-Zero Idle CPU on Windows** — Event-driven LED meters, bitmap-cached CRT scanlines, cached WASAPI sessions, and tab-aware polling keep idle/tray CPU usage near `0%`.
- **Battery & Network Friendly on Android** — Visualizers and tab payloads only stream when that tab is open; includes a **Battery & Network Saver** mode and **zero third-party Gradle dependencies** (~1 MB APK).
- **Trusted Pairing (HMAC-SHA256)** — Single-use 6-digit pairing codes (10-min expiry, brute-force lockout), persistent per-device authentication, instant device revocation, and **1-click Windows Firewall setup**.

---

## 🎨 Design Studio, Themes & Timelines

Both the Windows receiver and Android companion ship with an interactive **Design Studio** inside **Settings** with **live visual preview before applying**:

<div align="center">
  <img src="docs/assets/ui_directions_preview.png" alt="Audio Hub Modern UI Directions & Liquid Glass" width="100%" />
  <br /><br />
  <img src="docs/assets/ui_palettes_modern.png" alt="Audio Hub 14 Modern Dark & Frosted Light Palettes" width="100%" />
  <br /><br />
  <img src="docs/assets/timeline_characters_preview.png" alt="Audio Hub Animated Character Timelines" width="49%" />
  <img src="docs/assets/timeline_simple_modern_preview.png" alt="Audio Hub Simple & Modern Timelines" width="49%" />
</div>

- **8 Selectable Modern Designs with Dynamic Layout Switching**: *Liquid Glass Studio*, *Bento Command Deck*, *Pro Mixer Console*, *Zen Spatial Split*, *Studio Hardware*, *Obsidian Glass*, *Midnight Acoustic*, and *Neo-Cyber Modern* — dynamically switching between a floating Liquid Glass sidebar rail / top glass pill bar on Windows, and a floating Liquid Glass bottom capsule dock + sticky Now-Playing mini-player pill / top glass bar on Android.
- **14 Dark & Frosted Light Palettes**: 4 curated signature colors per design + full 14-palette library (*Frosted Glacier*, *Liquid Aurora*, *Graphite Vermilion*, *Champagne Gold*, *Prism Rose Quartz*, *Electric Cobalt*, *Velvet Emerald*, *Crimson Carbon*, *Amethyst Mist*, *OLED Titanium*, *Porcelain Light*, *Alabaster Light*, *Neo Matrix*, *Modern Vaporwave*).
- **3 Liquid Glass Material Modes**: **Here & There**, **Full Glass**, and **Solid Matte**, plus **OLED Pure Black** and optional **CRT Scanlines**.
- **10 Interactive Media Timeline Styles**: *Pac-Man Arcade*, *Arcade Ghost*, *Rainbow Cat*, *Starlight Rocket*, *Liquid Wave Shark*, *Custom Any Character / Emoji* (with 4 trail styles), *Simple Clean Pill*, *Liquid Glass Capsule*, *Studio Audio Waveform*, and *Living Squiggle Wave* — all live-scrubbable right inside Settings before tapping **Apply Design**.

---

## 📦 Downloads

Grab the latest pre-built binaries from the [**GitHub Releases**](https://github.com/Samy335/AudioHub/releases/latest) page:

| Platform | File | Requirements |
| :--- | :--- | :--- |
| **Windows PC** | [`AudioHub.exe`](https://github.com/Samy335/AudioHub/releases/latest/download/AudioHub.exe) | Windows 10 (2004+) / Windows 11 & [.NET 8 Desktop Runtime](https://dotnet.microsoft.com/download/dotnet/8.0) |
| **Android Phone** | [`Audio Hub.apk`](https://github.com/Samy335/AudioHub/releases/latest/download/Audio.Hub.apk) | Android 7.0+ (API 24+); Phone → PC Wi-Fi audio requires Android 10+ |

---

## 🚀 Quick Start

1. **Launch `AudioHub.exe` on Windows**
   - Open the **WI-FI** tab, click **ALLOW FIREWALL** (once), and verify **START RECEIVING** is active.
   - Note the 6-digit **Pairing Code** shown on screen.
2. **Install & Open `Audio Hub.apk` on Android**
   - Make sure your phone and PC are on the same Wi-Fi network.
   - Tap **FIND PC** — Audio Hub automatically discovers your PC over UDP.
   - Enter the 6-digit pairing code and tap **PAIR**.
3. **Start Streaming & Controlling**
   - Use **AUDIO** to stream Phone → PC, Microphone → PC, or PC → Phone.
   - Switch to **MIXER**, **MEDIA**, **DECK**, **DISCORD**, or **POWER** anytime — hide tabs you don't use in **SET**.

<details>
<summary><strong>🎙️ Setting Up Your Phone as a Windows Microphone (VB-CABLE)</strong></summary>

1. In Windows Audio Hub → **WI-FI** tab, click **Install Virtual Microphone** to download and install the official [VB-CABLE](https://vb-audio.com/Cable/) driver.
2. Audio Hub automatically selects **CABLE Input** as the phone mic target.
3. Start **PHONE MIC → PC** on Android, then pick **CABLE Output** as your microphone in Discord, OBS, or Zoom.

</details>

<details>
<summary><strong>🎮 Enabling Live Discord Voice Channel Roster (Optional RPC)</strong></summary>

Mute, Deafen, and Go Live hotkeys work immediately out of the box. To also display who is in your Discord voice channel in real time:
1. Create a free local application at the [Discord Developer Portal](https://discord.com/developers/applications) with redirect URI `http://127.0.0.1`.
2. Enter your Client ID & Client Secret in Windows Audio Hub → **SETTINGS** → **Discord RPC** and click **Connect**.

</details>

<details>
<summary><strong>📱 Android Version Compatibility Matrix</strong></summary>

| Android Version | Phone Mic → PC | PC Audio → Phone | Mixer, Media, Deck, Discord, Power | Phone Audio → PC (Wi-Fi) |
| :--- | :---: | :---: | :---: | :---: |
| **Android 7 – 9** (API 24–28) | ✅ | ✅ | ✅ | Use **Bluetooth** tab on PC |
| **Android 10+** (API 29+) | ✅ | ✅ | ✅ | ✅ |

</details>

---

## 🏗️ Architecture

```mermaid
flowchart LR
    subgraph Android["📱 Android Companion (Kotlin · Zero Deps)"]
        UI["7 Tabs · Design Studio · 10 Timelines<br/>Audio · Mixer · Media · Deck · Discord · Power · Settings"]
        AStream["PcmStreamer / PcAudioPlayer / WindowVideoClient"]
        ACtrl["MixerClient + Touchpad/Watch Input + PcAuth"]
        AFind["PcFinder"]
    end

    subgraph Windows["🖥️ Windows Receiver (.NET 8 WPF)"]
        WDisc["DiscoveryResponder<br/>UDP :5531"]
        WAudio["WifiAudioReceiver + WindowVideoStreamer<br/>TCP :5530 · WASAPI / DWM / WinRT"]
        WCtrl["ControlServer<br/>TCP :5532 · NDJSON"]
        WSvc["Mixer · SMTC Media · WindowInput<br/>StreamDeck · Discord RPC · Power"]
    end

    AFind <-->|"UDP 5531<br/>BAH-DISCOVER1 / BAH-HERE1"| WDisc
    AStream <-->|"TCP 5530 (Auth + PCM / JPEG)<br/>BAH1 · BAM1 · BAP1 · BAV1"| WAudio
    ACtrl <-->|"TCP 5532 (Auth + NDJSON)<br/>State · Seek · Touch · Keys"| WCtrl
    WCtrl --- WSvc
```

See [docs/PROTOCOL.md](docs/PROTOCOL.md) for the complete binary handshake, audio framing, and JSON control specification.

---

## 🛠️ Build from Source

### Windows Receiver (`windows/`)
Requires the [.NET 8 SDK](https://dotnet.microsoft.com/download/dotnet/8.0) on Windows 10 (2004+) or Windows 11:
```powershell
cd windows
dotnet publish AudioHub.csproj -c Release
```
Output: `windows/bin/Release/net8.0-windows10.0.19041.0/win-x64/publish/AudioHub.exe`

### Android Companion (`android/`)
Requires **JDK 17** and **Android SDK Platform 34**:
```bash
cd android
./gradlew assembleDebug
```
Output: `android/app/build/outputs/apk/debug/Audio Hub.apk`

---

## 📁 Repository Layout

```text
AudioHub/
├── windows/                 # Windows .NET 8 WPF receiver, services & Python test tools
│   ├── Controls/            # Event-driven LED meter control
│   ├── Services/            # Bluetooth, Wi-Fi PCM, WASAPI Mixer, SMTC Media, Stream Deck, Discord RPC, Power, Themes
│   └── tools/               # Python CLI test scripts (discovery, test tone, mixer)
├── android/                 # Dependency-free Kotlin Android companion app (API 24–34)
│   └── app/src/main/        # Kotlin sources, portrait/landscape layouts, adaptive icons & themes
├── docs/
│   ├── assets/              # Banner, logo & theme showcase artwork
│   └── PROTOCOL.md          # Complete LAN discovery, auth, audio & JSON control spec
├── .github/workflows/       # Automated GitHub Actions CI & Release pipeline
├── CHANGELOG.md             # Version history
├── CONTRIBUTING.md          # Contributor & build guidelines
└── LICENSE                  # MIT License
```

---

## 🤝 Contributors

- **[Samy335](https://github.com/Samy335)** — Creator & Maintainer
- **Antigravity (Google DeepMind)** — AI Engineering Assistant (Design Studio, Timeline Styles, Watch Live Video, Direct Touch Control, Bluetooth & Layout Architecture)
- **Claude (Anthropic)** — AI Engineering Assistant

---

## 📄 License

Distributed under the **MIT License**. See [LICENSE](LICENSE) for details.
