# Contributing to Audio Hub

Thank you for your interest in contributing to **Audio Hub**!

## Repository Structure

- `windows/` — Windows 10/11 receiver (`.NET 8`, WPF, `NAudio.Wasapi`).
- `android/` — Android companion app (Kotlin, Android SDK 34, `minSdk 24`).
- `docs/` — Wire protocol documentation and visual assets.

## Design Principles

1. **Zero Third-Party Android Dependencies**: `android/app/build.gradle.kts` intentionally uses only Android platform APIs to keep the APK tiny, fast, and maintainable. Please avoid adding external Gradle libraries unless discussed first.
2. **Protocol Parity**: Any change to UDP discovery, HMAC-SHA256 auth, TCP audio framing, or TCP control JSON commands must be kept in sync across `windows/`, `android/`, `windows/tools/`, and `docs/PROTOCOL.md`.
3. **Near-Zero Idle Overhead**: Avoid polling timers or animations that wake the CPU/UI thread when minimized to tray or on inactive tabs.

## Local Build & Verification

### Windows Receiver
Requires the **.NET 8 SDK** on Windows 10 (2004+) or Windows 11:
```powershell
cd windows
dotnet build AudioHub.csproj
dotnet publish AudioHub.csproj -c Release
```
Output executable: `windows/bin/Release/net8.0-windows10.0.19041.0/win-x64/publish/AudioHub.exe`

### Android Companion
Requires **JDK 17** and **Android SDK Platform 34**:
```powershell
cd android
./gradlew assembleDebug
```
Output APK: `android/app/build/outputs/apk/debug/Audio Hub.apk`

### Protocol Test Scripts
```bash
python windows/tools/find_pc.py
python windows/tools/send_test_tone.py <pc-ip> 5 --code <6-digit-code>
python windows/tools/mixer_client.py <pc-ip> --code <6-digit-code>
```

## Pull Requests

1. Fork the repository and create a descriptive feature branch.
2. Keep commits focused and verify both Windows (`dotnet build`) and Android (`./gradlew assembleDebug`) build cleanly.
3. Fill out the pull request template with what changed and how you tested it.
