# Audio Hub - Android app

Retro-styled companion for the Audio Hub Windows app. It sends over Wi-Fi:

- **Phone audio** to the PC speakers (anything playing on the phone)
- **Microphone** to the PC (use it as a wireless mic, or as a Windows microphone with a virtual cable)

Both can run at the same time and keep running with the screen off.

## Build and install

1. Install **Android Studio** (https://developer.android.com/studio).
2. Open this folder (`AudioHubAndroid`) in Android Studio. Let Gradle sync. If it offers to install Android SDK 34 or to upgrade the Gradle / Android Gradle Plugin versions, accept.
3. On the phone, turn on **Developer options > USB debugging**, connect it with a cable, and press the green **Run** button.

To get a file you can install without a cable: **Build > Build APK(s)**, then copy `app/build/outputs/apk/debug/app-debug.apk` to the phone and open it.

Requires Android 11 or newer.

If Android Studio says `Unknown command-line option '--jvm-vendor'`, the Gradle version is too old for your Studio. This project uses Gradle 8.11.1 (`gradle/wrapper/gradle-wrapper.properties`). If you still see it after syncing, close the project, delete the `.gradle` and `.idea` folders inside `AudioHubAndroid`, and open it again.

## Use

1. On the PC, run Audio Hub and press **Start receiving**. Note the address it shows (for example `192.168.1.20`).
2. Connect the phone to the same Wi-Fi network.
3. Tap **FIND PC**. The app searches the Wi-Fi and fills in the PC address (it also does this by itself the first time you open the app). If it finds several PCs it lets you choose. You can still type the address by hand. Then press **START** on the audio panel and/or the microphone panel.
4. Pair once: on the PC open the **WI-FI** tab, read the pairing code, type it in the **PAIRING CODE** field on the phone and tap **PAIR**. Unpaired phones are refused, and START is blocked until you pair. The phone is remembered afterwards (re-pair if you pressed FORGET on the PC).
5. Allow the permissions Android asks for. For phone audio, Android shows a screen-capture prompt; that is how Android allows audio capture. Nothing on your screen is recorded or sent, only audio.

For the microphone to work as a Windows microphone, follow the "Phone microphone" steps in the Windows README (virtual cable).

## Tabs

- **AUDIO**: find the PC, send phone audio and the microphone.
- **MIXER**: the PC's volume mixer. One slider for the main volume and one for every app playing sound on the PC, each with a level meter and an ON/OFF (mute) button. The PC must be running Audio Hub with receiving on. Works in portrait and landscape.

The app keeps the connection by itself. If the PC cannot be reached a few times in a row (for example because the router gave it a new address), the app searches the network again and switches to the PC with the same name, or to the only PC it finds. This applies to the mixer and to running audio/microphone streams.

## Android versions

The app installs on Android 7.0 (API 24) and newer, including the latest versions.

| Android | Microphone | Mixer, pairing, find PC | Phone audio to PC |
|---|---|---|---|
| 7, 8, 9 | yes | yes | no (Android does not let apps capture other apps' audio before version 10) |
| 10 and newer | yes | yes | yes |

On Android 7 to 9, use Bluetooth for phone audio (the Bluetooth tab on the PC). Everything else works the same.

## Notes

- Some apps block audio capture (many streaming and video apps do). Their sound will arrive as silence. Music players, browsers and most games work.
- Typical delay is 100-300 ms over Wi-Fi. That is fine for music and the microphone, but video will be slightly out of sync.
- If the link drops, the app retries every 2 seconds until you press STOP.
- Bluetooth microphone is not included: Windows has no public way to accept a phone as a Bluetooth microphone.

## Project layout

```
app/src/main/java/com/audiohub/phone/
  MainActivity.kt    retro screen, permissions
  StreamService.kt   background service (notification, capture setup)
  PcmStreamer.kt     capture loop + network sender with auto-reconnect
  LedMeterView.kt    LED level meter
  ScanlineView.kt    CRT scanline overlay
app/src/main/res/    colors, styles, retro drawables, layout, icon
```
