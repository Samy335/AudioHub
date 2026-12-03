# Audio Hub

A Windows app that turns your PC into a speaker for your phone or tablet.

- **Bluetooth**: pick a paired phone and press Connect. Windows plays its audio through your default speakers (uses the built-in `AudioPlaybackConnection` API, so it needs Windows 10 version 2004 or newer).
- **Wi-Fi**: press "Start receiving". The app shows your PC's address(es). A sender on the same network connects to `<address>:5530` and streams audio.

## Build and run

1. Install the **.NET 8 SDK** (https://dotnet.microsoft.com/download) on your Windows PC.
2. Open a terminal in this folder and run:

```
dotnet run
```

To make a small single exe (a couple of MB; needs the .NET 8 Desktop Runtime on the PC that runs it):

```
dotnet publish -c Release
```

The result is `AudioHub.exe` in `bin\Release\net8.0-windows10.0.19041.0\win-x64\publish\`.

To make an exe that runs on PCs without .NET installed (much bigger, about 60-100 MB):

```
dotnet publish -c Release --self-contained true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true
```

Or open the folder in **Visual Studio 2022** (with the ".NET desktop development" workload) and press F5.

## System tray

Minimizing the window hides it to the system tray (the icons next to the clock; check the `^` arrow if it is not visible). Audio keeps playing. Double-click the tray icon or right-click it and choose **Open Audio Hub** to bring the window back. Right-click > **Exit** quits the app. By default the window's close button also hides it to the tray; you can change that in the **Settings** section of the Wi-Fi tab.

## Tabs

The window has two tabs, styled like the phone app:

- **BLUETOOTH**: pick a paired phone and press the single button, which reads **CONNECT** or **DISCONNECT** depending on the state. A status light next to it is lit while connected.
- **WI-FI**: the receiver, status lights, the pairing code, the phone microphone and the settings. The lights show whether the receiver is listening and which paired phones are connected for phone audio, microphone and the volume mixer (the phone's name and address are shown next to each light).

## Pairing code (only your phones can connect)

Phones must be paired before the PC accepts audio, microphone or mixer connections. In the **WI-FI** tab, **[2] PAIRING CODE** shows a 6-digit code. In the phone app type it in the pairing field and tap **PAIR**.

- The code works once and is valid for 10 minutes. After 5 wrong tries it is locked until you press **NEW CODE**.
- After pairing, the phone is remembered (the list of paired phones is below the code) and connects by itself. Press **FORGET** to remove a phone; it must then be paired again.
- On first run, when no phone is paired yet, a code is shown automatically. Later codes only appear when you press NEW CODE.
- Finding the PC (UDP 5531) is not protected; it only reveals the PC name.
- Security note: this keeps unknown devices and casual snoopers out. Audio itself is not encrypted, and someone sniffing the network at the exact moment of pairing could learn the key, so pair on a network you trust.

Test tools: `python tools/send_test_tone.py <pc-address> --code 123456` and `python tools/mixer_client.py <pc-address> --code 123456` (code only the first time; the key is saved in your home folder).

## Settings (in the WI-FI tab)

- **Closing the window minimizes it to the tray** (on by default). Turn it off if you want the close button to quit.
- **Start receiving automatically** (on by default): phones can find the PC as soon as the app opens.
- **Start with Windows**: Audio Hub starts hidden in the tray when you sign in.

Settings are saved in `%AppData%\AudioHub\settings.json`.

## Volume mixer (control PC app volumes from the phone)

While receiving, the Android app's **MIXER** tab shows the main volume and one slider for every app that plays sound on the PC (like the Windows Volume Mixer or EarTrumpet), with a level meter and an on/off (mute) button for each. It follows the PC's default speakers, so it keeps working when you switch headphones. Several programs of the same app (for example all Chrome processes) are shown as one slider.

Control protocol (TCP port 5532, one JSON object per line): the PC sends `{"type":"state","device":...,"master":{...},"apps":[...]}` about 5 times a second; the phone sends `{"cmd":"volume","id":"chrome","value":0.4}` or `{"cmd":"mute","id":"chrome","value":true}`. Use id `master` for the main volume. Test from any computer: `python tools/mixer_client.py <pc-address>`.

## Using Bluetooth

1. Pair your phone with the PC once: Settings > Bluetooth & devices > Add device.
2. In Audio Hub press **Refresh**, select the phone, press **Connect**.
3. On the phone, choose the PC as the audio output if it doesn't switch automatically.

## Testing Wi-Fi

Allow Audio Hub through Windows Firewall when asked (private networks). Then, from any computer on the same network:

```
python tools/send_test_tone.py <pc-address> 5
```

You should hear a 5 second tone and see the level bar move.

## Phone microphone

Windows cannot create a virtual microphone without a driver, so Audio Hub plays the phone's microphone into an output device you choose, and a free virtual audio cable turns that into a microphone:

1. Press **Install virtual microphone** in the "Phone microphone" card (shown only when no virtual cable is installed). Audio Hub downloads the official **VB-CABLE** package from vb-audio.com and starts its installer. Windows asks for administrator permission, then press **Install Driver** in the VB-CABLE window. Restart the PC if Windows asks. (VB-CABLE is donationware by VB-Audio Software, vb-cable.com. Contributions are welcome.)
2. In Audio Hub, the "Phone microphone" card finds **CABLE Input** and selects it automatically (press **Refresh** if you installed the cable while the app was open). The card tells you whether the cable is installed and ready.
3. Press **Start receiving**, then start the microphone in the Android app (see `AudioHubAndroid`).
4. In Discord, Zoom, OBS and so on, choose **CABLE Output** as your microphone.

You can also pick your normal speakers instead, to hear the phone's microphone through the PC (a wireless mic).

## Automatic discovery

While **Start receiving** is on, Audio Hub answers discovery requests on UDP port **5531**. The Android app's **FIND PC** button broadcasts a request and fills in the PC's address from the reply, so nobody has to type an IP address. Allow Audio Hub through Windows Firewall on **private networks** (it asks the first time).

Test from another computer on the network: `python tools/find_pc.py`

Discovery protocol: the sender broadcasts the text `BAH-DISCOVER1` to UDP 5531; the PC replies directly to the sender with `BAH-HERE1|<pc name>|5530`.

If the phone can't find the PC (some routers block device-to-device traffic, "AP isolation" or "guest network"), type the address by hand instead.

## Wi-Fi protocol (for building a phone sender)

TCP connection to port **5530**. All numbers are little-endian.

Every connection (also port 5532) starts with a pairing handshake. The PC sends a 16-byte nonce. A paired phone answers `0x01`, its 16-byte device id and `HMAC-SHA256(key, "BAH-AUTH" + nonce + deviceId)`. To pair, the phone answers `0x02`, device id, name length (1 byte), name, a 16-byte phone nonce and `HMAC-SHA256(code, "BAH-PAIR" + nonce + phoneNonce + deviceId)`; both sides then use `HMAC-SHA256(code, "BAH-KEY" + nonce + phoneNonce + deviceId)` as the key. The PC replies `0x01` + name length + PC name (accepted; for pairing the connection then ends), `0x00` (refused) or `0x02` (no valid code). Only after `0x01` does the data below follow. See `tools/hubauth.py` for a short implementation.

| Bytes | Meaning |
|---|---|
| 0-3 | Magic: `BAH1` = phone audio (plays on the speakers), `BAM1` = phone microphone (plays on the device chosen in the microphone card) |
| 4-7 | Sample rate (int32), e.g. 48000 |
| 8-9 | Channels (int16), 1 or 2 |
| 10-11 | Bits per sample (int16), must be 16 |
| 12+ | Raw interleaved 16-bit PCM until the sender disconnects |

Send audio in small chunks (about 20 ms) at real-time speed. The receiver pre-buffers 100 ms and re-syncs automatically if the buffer grows past 300 ms.

The Android app in `AudioHubAndroid` implements this. iOS does not allow apps to capture system audio, so an iPhone would need an AirPlay receiver instead (not included).

## Project layout

```
AudioHub.csproj
App.xaml / App.xaml.cs           theme (colors, buttons, cards)
MainWindow.xaml / .cs            the UI
Services/BluetoothReceiver.cs    Bluetooth connection logic
Services/WifiAudioReceiver.cs    TCP listener + NAudio playback
tools/send_test_tone.py          test sender
```

## Ideas for next steps

- Tray icon and start-with-Windows option
- Android companion app that implements the protocol above
- Opus compression to lower Wi-Fi bandwidth
- mDNS discovery so phones find the PC automatically
- AirPlay receiver for iPhone/iPad
