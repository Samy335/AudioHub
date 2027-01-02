# Changelog

All notable changes to **Audio Hub** are documented in this file.

## [2.3.7] - 2027-01-02

### Added
- **Chrome GPU Upscaler Controls in Watch Live (`WindowInputService.cs`, `activity_media_watch.xml`, `MediaWatchActivity.kt`)**:
  - Added **`⚡ UPSCALE (Alt+Shift+U)`** and **`◫ OVERLAY (Alt+Shift+S)`** buttons to the Android Watch Live HUD (visible automatically for Chrome / YouTube-in-Chrome sessions).
  - Windows focuses the target Chrome window and sends `ALT+SHIFT+U` / `ALT+SHIFT+S` (and now supports arbitrary `MOD+KEY` combos via `win_input`).

## [2.3.6] - 2026-12-31

### Fixed
- **Mini-Player Pill Animation Glitch (`RetroTheme.kt`)**: Added target-state tracking (`WeakHashMap<View, Boolean>`) to `animateSlideVisible()` so repeated UI ticker updates no longer cancel and restart the slide/fade animation mid-flight.

## [2.3.5] - 2026-12-31

### Improved
- **Android UI/UX & Native Animations (`RetroTheme.kt`, `MainActivity.kt`)**:
  - Added springy button press feedback (`OvershootInterpolator` rebound + subtle `KEYBOARD_TAP` haptic tick).
  - Added staggered upward panel entrances on tab switches, active tab micro-pop with automatic horizontal scroll-into-view, smooth slide/fade transitions for the sticky Now-Playing mini-player pill and cross-tab update banner, staggered card entrances for Media cards & Stream Deck rows, and album-art crossfades on track changes. Respects `animationStyle == "off"`.

## [2.3.4] - 2026-12-26

### Fixed
- **Cross-Tab Update Banner UI (`activity_main.xml`, `MainWindow.xaml`)**: Switched Android's update banner from `tag="panel"` to `tag="glassChrome"` so theme padding doesn't bloat it, added a clean title + subtitle layout with `ellipsize="end"`, and removed the hardcoded `34dp` button height that clipped `Update` / `×`. Added `TextWrapping="Wrap"` to Windows banner text.

### Improved
- **Cached Update Installer Reuse (`AppUpdater.kt`, `ApkFileProvider.kt`, `UpdateService.cs`, `MainActivity.kt`, `MainWindow.xaml.cs`)**: Moved Android's downloaded APK into `filesDir/updates` with `cached_tag` tracking, and verified existing downloaded binaries on both Android and Windows (size, header, SHA-256). Reloading or closing the app now reuses the downloaded update (`Install vX.Y.Z`) instead of re-downloading it.

## [2.3.3] - 2026-12-26

### Fixed
- **Bluetooth Reconnect Silent Audio (`BluetoothReceiver.cs`)**: Upgraded the automatic A2DP audio session wake-up nudge (`ScheduleAudioSessionRefresh`) to run on every `Opened` transition (manual connect, reused connection, sibling re-attach, and remote reconnect), use single-flight generation cancellation, check across multiple passes (`700ms` / `1500ms` / `1800ms`) so late-created sessions are caught, and guarantee unmute via `try/finally` without overriding intentional user mutes.

## [2.3.2] - 2026-12-24

### Added
- **Configurable Discord Keybinds from Android (Two-Way Sync)**:
  - Added a **`[3] DISCORD KEYBINDS`** card and **`[ EDIT KEYBINDS ]`** dialog on the Android Discord tab (`tab_discord.xml`, `MainActivity.kt`, `MixerState.kt`, `MixerClient.kt`) to customize **Mute**, **Deafen**, and **Go Live / Stream** hotkeys to match PC Discord, with **Save to PC** and **Reset Defaults**.
  - Added `set_hotkeys` sync on Windows (`DiscordRpcService.cs`, `ControlServer.cs`) and exposed **Mute Hotkey** and **Deafen Hotkey** boxes alongside **Go Live Hotkey** in Windows Settings (`MainWindow.xaml`, `MainWindow.xaml.cs`).

## [2.3.1] - 2026-12-24

### Changed
- **App-Aware Media Tab Controls (Android)**: Video controls (`-10s`, `F FULL`, `C CC`, `+10s`, `▶ WATCH LIVE`, `TOUCHPAD`, and the sticky mini-player watch button) now appear only for video players and browsers (YouTube, Netflix, Twitch, VLC, Chrome, Edge, Firefox, Brave, Opera, etc.) and are automatically hidden for audio-only players (Spotify, YouTube Music, Apple Music, SoundCloud, Tidal, Deezer, etc.).

## [2.3.0] - 2026-12-24

### Added
- **In-App GitHub Auto-Updater (Windows & Android)**:
  - **Windows** (`UpdateService.cs`, `MainWindow.xaml`, `MainWindow.xaml.cs`): Checks GitHub Releases automatically after launch and adds an **App Updates** card in **Settings** plus a one-click **Update Available** banner. Downloads `AudioHub.exe` with live progress, verifies size, PE header (`MZ`), and SHA-256 digest, swaps the running binary safely via a detached updater script (with `.bak` rollback and UAC prompt only if needed), and relaunches.
  - **Android** (`AppUpdater.kt`, `ApkFileProvider.kt`, `AndroidManifest.xml`, `activity_main.xml`, `tab_settings.xml`, `MainActivity.kt`): Dependency-free updater checking GitHub Releases automatically after launch, with a portrait **Update Banner** and **[4] APP UPDATES** panel in **Settings**. Downloads & verifies the `.apk` (size, ZIP magic, SHA-256) into `cacheDir/updates` and launches Android's installer via a minimal read-only `ContentProvider` (`ApkFileProvider`), guiding users through **Install unknown apps** if needed and auto-resuming install on return.

### Fixed
- **Faster, More Reliable Android Auto-Connect (`PcFinder.kt`, `MixerClient.kt`, `MainActivity.kt`)**:
  - Scans IPv4 broadcast addresses across all active `NetworkInterface`s (Wi-Fi, hotspot, USB tethering) plus `ConnectivityManager` fallback, acquires a `WifiManager.MulticastLock`, retries UDP discovery every 300ms, and supports early return when the remembered PC replies.
  - Automatically runs host discovery when `host` is empty (every 2.5s) and after the very first failed TCP connect (1.5s timeout) instead of waiting 3 failed attempts (~12 seconds), connecting immediately on the next loop iteration without redundant `reconnect()` calls.

## [2.2.1] - 2026-12-14

### Changed
- **True Structural Layouts Across All 8 Design Architectures (Windows & Android)**:
  - **Windows** (`ThemeService.cs`, `MainWindow.xaml`, `MainWindow.xaml.cs`, `DesignPreviewControl.cs`): Each design now switches real navigation dock placement (**Left Rail**, **Wide Split Sidebar**, **Right Hardware Rail**, **Top Floating Pill**, **Full-Bleed Top Bar**, **Bottom Console Dock**, **Bottom Cyber HUD**) and dynamically rearranges workspace cards across **Single Stack**, **2-Column Bento / Hardware / Cyber Grids**, **3-Column Studio Rack**, and **Asymmetric 60/40 Split**.
  - **Android** (`RetroTheme.kt`, `MainActivity.kt`, `DesignPreviewView.kt`, `activity_main.xml`, `tab_power.xml`): Each design switches navigation dock modes (**Floating Capsule**, **Flush Edge-to-Edge Dock**, **Top Pill**, **Top Full-Glass**, **Top Neon Terminal**), **2-Column Audio Tiles** (`PHONE > PC` + `MIC > PC`), **4-Across Power Console Strip** vs **2×2 Grid**, header alignment/typography styles, and per-design card padding & border density.

### Fixed
- **Bluetooth A2DP Sink Reconnect & Multi-Device Stability (`BluetoothReceiver.cs`, `MainWindow.xaml.cs`, `MainWindow.xaml`)**:
  - Kept started `AudioPlaybackConnection` instances alive on remote disconnect (`StateChanged -> Closed`) and reused them on reconnect (`OpenAsync()`) instead of disposing & recreating them in the same process—fixing the immediate disconnect error when reconnecting a phone/tablet without restarting `AudioHub.exe`.
  - Preserved and re-attached sibling connected Bluetooth devices when disconnecting one device while multiple devices are connected, keeping other connected devices active and showing `Connected`.
  - Added 12s/15s WinRT timeouts on `StartAsync`/`OpenAsync`, `_busyIds` re-entrancy protection, `GetAdapterWarningAsync()` radio-off diagnostics, `AudioSessionControl` COM disposal, preserved device selection on refresh, and a 1-click **Windows BT Settings** button.

## [2.2.0] - 2026-12-03

### Added
- **Design Studio with Live Preview Before Apply (Windows & Android)**:
  - **8 Selectable Modern Designs** with real layout switching: *Liquid Glass Studio*, *Bento Command Deck*, *Pro Mixer Console*, *Zen Spatial Split*, *Studio Hardware*, *Obsidian Glass*, *Midnight Acoustic*, and *Neo-Cyber Modern*.
  - **Windows** dynamically switches between a floating Liquid Glass left sidebar rail and a full-width top segmented glass pill bar, with automatic dark/light DWM titlebar styling and vector preview (`DesignPreviewControl.cs`).
  - **Android** dynamically switches between a floating Liquid Glass bottom capsule dock (with a sticky Now-Playing mini-player pill) and a sleek top glass bar, with automatic light/dark system status bar icons and live miniature preview (`DesignPreviewView.kt`).
  - **14 Modern Dark & Frosted Light Palettes** (4 curated signature colors highlighted per design + *Porcelain Light* & *Alabaster Light*) and **3 Liquid Glass Material Modes** (*Here & There*, *Full Glass*, *Solid Matte*).
- **10 Interactive Media Timeline & Seek Bar Designs**:
  - *Pac-Man Arcade*, *Arcade Ghost*, *Rainbow Cat*, *Starlight Rocket*, *Liquid Wave Shark*, *Custom Any Character / Emoji* (with preset chips, free-text emoji/symbol input, and 4 trail styles), *Simple Clean Pill*, *Liquid Glass Capsule*, *Studio Audio Waveform*, and *Living Squiggle Wave* (`PacmanProgressView.kt`).
  - Live scrubbable animated preview directly inside **Settings → Design Studio** before applying, synced across both Media cards and the fullscreen Watch HUD.
- **Watch Live on Phone/Tablet (`BAV1` Window Video + Synced Audio)**:
  - Capture any PC media window (via DWM `PrintWindow` + screen-region fallback in `WindowVideoStreamer.cs`) or full monitor and stream low-latency JPEG video alongside synced PC audio (`BAP1`) into Android `MediaWatchActivity` with SD/HD/FHD quality switch, WIN/SCR switch, auto-hiding HUD, double-tap ±10s seek, and instant landscape rotation.
- **Video Quick Controls, Multi-Touch Trackpad Remote & Direct Touch-on-Video (`win_input`)**:
  - Per-card quick controls (`-10s`, `F FULL` fullscreen toggle, `C CC` captions toggle, `+10s`), plus a live multi-touch **Touchpad & Keyboard Remote** (`TouchpadView.kt` + `dialog_window_remote.xml`) for cursor movement, left/right/double click, 2-finger scroll, video hotkeys, and Unicode typing.
  - Direct **Touch-on-Video Control (`TOUCH:ON`)** in `MediaWatchActivity` mapping exact `fitCenter` touch coordinates to multi-monitor Windows screen coordinates (`WindowInputService.cs`) for tap left-click, long-press right-click, 1-finger drag, and 2-finger scroll.

### Fixed
- **Watch → Back Disconnect Race**: Added `activeClient` ownership guard in `MixerClient.kt` and symmetric `onResume()`/`onPause()` lifecycle in `MediaWatchActivity.kt` so closing Watch mode always auto-reconnects cleanly to the host.
- **Liquid Glass `LayerDrawable` Padding & Multi-Card Media Layout**: Preserved view padding when applying Liquid Glass backgrounds in `RetroTheme.kt` and added 1.5s async timeouts in `MediaControlService.cs` so slow media players never stall SMTC updates for other apps.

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
