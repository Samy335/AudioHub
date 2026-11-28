# Changelog

All notable changes to **Audio Hub** are documented in this file.

## [2.1.0] - 2026-11-28

### Added
- **Full Android Adaptive & Legacy App Icons**: Crisp retro CRT icons across `mipmap-mdpi` through `mipmap-xxxhdpi` (`ic_launcher.png` + `ic_launcher_round.png`), Android 8+ adaptive vector icons (`mipmap-anydpi-v26`), Android 13+ Material You monochrome themed icons (`mipmap-anydpi-v33`), and a custom foreground notification speaker icon (`ic_stat_audiohub`).
- **GitHub Repository & CI/CD Pipeline**: Automated GitHub Actions workflow building `AudioHub.exe` and `Audio Hub.apk`, hero banner & theme showcase graphics, wire protocol spec (`docs/PROTOCOL.md`), issue/PR templates, and MIT License.

### Changed
- Configured Android APK output filename to `Audio Hub.apk` and synced versions to `2.1` (`versionCode = 21`) on Android and `2.1.0` on Windows.

## [2.0.0] - 2026-11-28

### Added
- **10 Retro CRT Themes (Windows & Android)**: Matrix Green, Amber CRT, Cyber Cyan, Crimson Synth, Vaporwave, Ultraviolet, Solar Orange, Emerald Mint, Cobalt Blue, and Ice Mono (`ThemeService.cs` & `RetroTheme.kt`).
- **Deep Android UI/UX Customization**: 10 mix-and-match accent overrides, OLED Pure Black mode, Sharp/Rounded/Pill corners, Outline/Tinted/Neon button styles, Slide/Fade/Pop/Off tab & button press animations, compact density, custom header callsign, and optimized portrait & landscape layouts.

## [1.5.0] - 2026-11-26

### Added
- **Stream Deck (`DECK` tab)**: Global Windows hotkeys (`SendInput`), URL launcher, and automatic Windows Start Menu `.lnk` scanner with real 48×48 shell icon extraction (`SHGetFileInfo`), categorized Add Shortcut popup, category filtering, and responsive 2/3/4-column grid.
- **Discord Voice Control (`DISCORD` tab)**: Instant Mute, Deafen, and Go Live controls plus optional local Discord RPC IPC (`\\.\pipe\discord-ipc-*`) voice-channel member roster and join/leave alerts.
- **Hideable Tabs & Retro Dialogs**: Toggle unused tabs on/off in Settings, with custom retro-styled modal dialogs.

### Fixed
- **Bluetooth Disconnect Freeze & Silent Reconnect**: Made `AudioPlaybackConnection` disconnect fully asynchronous (eliminating the 4-second UI freeze), unsubscribed stale `StateChanged` handlers, added post-dispose settle timing, and refreshed audio sessions so audio resumes cleanly on reconnect.

## [1.3.0] - 2026-11-24

### Added
- **Android Settings Tab (`SET`)**: Visualizers toggle, Battery & Network Saver mode (1.5s sync & skip album art), and CRT Scanlines toggle.

### Changed & Optimized
- **Near-Zero Windows Idle CPU**: Event-driven `LedMeter`, bitmap-cached CRT scanlines, conditional timers, 2-second cached WASAPI sessions in `MixerService`, and tab-aware `ControlServer` polling cut Windows idle usage from ~5% to ~0%.
- **On-Demand Android Sync & Low-Overhead Audio**: Visualizers and tab state only stream when their tab is active; audio streams default to raw PCM after HMAC-SHA256 pairing/auth to reduce phone battery drain.

## [1.2.0] - 2026-11-23

### Added
- **Multi-App Media Player (`MEDIA` tab)**: Controls multiple concurrent Windows SMTC sessions independently with album artwork, app emblems, playback controls, and app-only Windows mixer volume sliders.
- **Dedicated Remote Power Tab (`POWER`)**: Lock, Sleep, Restart, and Shutdown controls with confirmation prompts and a PC-side `AllowRemotePower` toggle.
- **One-Click Windows Firewall Setup** (`FirewallHelper.cs`).

## [1.1.0] - 2026-11-23

### Added
- **PC Audio → Phone ("Wireless Headphones")**: Stream Windows system audio to Android over Wi-Fi via `WasapiLoopbackCapture` (`BAP1`) and Android `AudioTrack` (`PcAudioPlayer.kt`).
- Standardized Android Gradle Wrapper to `8.11.1` for reliable CLI builds.

## [1.0.0] - 2026-11-14

### Added
- Initial Windows `.NET 8 WPF` receiver with Bluetooth A2DP sink, Wi-Fi phone audio (`BAH1`), phone microphone (`BAM1` + 1-click VB-CABLE installer), UDP LAN discovery, 6-digit HMAC-SHA256 pairing, and per-app Windows Volume Mixer.
- Initial dependency-free Android Kotlin companion app with retro CRT styling.
