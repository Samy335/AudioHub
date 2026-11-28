# Audio Hub — Android Companion

The zero-dependency Kotlin Android companion app for **Audio Hub** (`minSdk 24`, `targetSdk 34`). See the [root README](../README.md) for the full feature overview and usage guide.

## Requirements
- **JDK 17**
- **Android SDK Platform 34** (with `ANDROID_HOME` or `local.properties` pointing to your SDK)

## Build APK via Command Line
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/Audio Hub.apk`

## Compatibility
| Android Version | Microphone | Mixer, Media, Deck, Discord, Power, PC Audio → Phone | Phone Audio → PC (Wi-Fi) |
| :--- | :---: | :---: | :---: |
| **Android 7 – 9** (API 24–28) | Yes | Yes | Use Bluetooth tab on PC |
| **Android 10+** (API 29+) | Yes | Yes | Yes |
