# Audio Hub Wire Protocol Specification (v2.2)

Audio Hub uses three local network ports between the Windows receiver (`windows/`) and the Android companion (`android/`). All binary integers are **little-endian**.

| Port | Transport | Purpose | Windows Implementation | Android Implementation |
| :--- | :--- | :--- | :--- | :--- |
| **5531** | UDP | LAN PC auto-discovery | `Services/DiscoveryResponder.cs` | `PcFinder.kt` |
| **5530** | TCP | Bi-directional PCM audio, mic & live window video streams | `Services/WifiAudioReceiver.cs`, `WindowVideoStreamer.cs` | `PcmStreamer.kt`, `PcAudioPlayer.kt`, `WindowVideoClient.kt` |
| **5532** | TCP | Pairing, live NDJSON control, seek & remote touch/key input | `Services/ControlServer.cs`, `WindowInputService.cs` | `MixerClient.kt`, `PcAuth.kt`, `MediaWatchActivity.kt` |

---

## 1. LAN Discovery (UDP 5531)

1. The Android client broadcasts the ASCII payload `BAH-DISCOVER1` to `255.255.255.255:5531` (and subnet broadcast).
2. Any listening Windows Audio Hub instance replies directly to the sender's IP/port with:
   ```text
   BAH-HERE1|<MachineName>|5530
   ```
3. Discovery exposes only the machine hostname and port; it does not grant audio or control access.

---

## 2. Authentication & Pairing Handshake (TCP 5530 & 5532)

Every TCP connection starts with a challenge-response handshake (`DeviceAuth.cs` / `PcAuth.kt`):

1. **Server Challenge**: PC sends a random 16-byte `serverNonce`.
2. **Client Response**: Phone sends `mode` (1 byte) + `deviceId` (16 bytes):
   - **Mode `0x01` (Trusted Device Auth)**:
     - Client sends 32-byte `HMAC-SHA256(sharedKey, "BAH-AUTH" + serverNonce + deviceId)`.
   - **Mode `0x02` (First-Time Pairing)**:
     - Client sends `nameLen` (1 byte, max 40) + `name` (UTF-8) + `clientNonce` (16 bytes) + 32-byte `HMAC-SHA256(codeAscii, "BAH-PAIR" + serverNonce + clientNonce + deviceId)`.
     - Both sides independently derive the persistent 32-byte device key (never transmitted over the network):
       ```text
       sharedKey = HMAC-SHA256(codeAscii, "BAH-KEY" + serverNonce + clientNonce + deviceId)
       ```
3. **Server Verdict**:
   - `0x01` + `pcNameLen` (1 byte) + `pcName` (UTF-8) → Accepted (pairing connections close immediately after saving the key).
   - `0x00` → Refused (unknown device or wrong code).
   - `0x02` → No active pairing code.

### Pairing Security Controls
- Pairing codes are 6 numeric ASCII digits, **single-use**, expire after **10 minutes**, and lock after **5 failed attempts**.
- Pressing **FORGET** on Windows immediately cancels all active TCP sessions belonging to that `deviceId`.

---

## 3. Audio Stream Framing (TCP 5530)

After an accepted `0x01` auth handshake:

### Phone → PC (`BAH1` / `BAM1`)
The phone sends a 12-byte stream header followed by continuous interleaved 16-bit signed PCM frames:

| Offset | Size | Field |
| :--- | :--- | :--- |
| `0..3` | 4 bytes | Magic: `BAH1` (Phone system audio → PC speakers) or `BAM1` (Phone mic → selected device / VB-CABLE) |
| `4..7` | `int32` | Sample rate (e.g. `48000`) |
| `8..9` | `int16` | Channels (`1` or `2`) |
| `10..11` | `int16` | Bits per sample (`16`) |
| `12+` | stream | Raw interleaved 16-bit PCM |

### PC → Phone "Wireless Headphones" (`BAP1`)
1. Phone sends the 4-byte magic `BAP1`.
2. PC captures system output via `WasapiLoopbackCapture`, replies with a 12-byte header (`BAP1` + `sampleRate` + `channels` + `bitsPerSample`), and streams raw 16-bit PCM until disconnected.

### Live PC Window / Screen Video Stream (`BAV1`)
1. Phone sends the 4-byte magic `BAV1`, followed by `[uint16_LE jsonLen][UTF-8 JSON request]` specifying target window (`id`, `app`, `appId`, `mixerId`, `title`), `mode` (`"window"` or `"screen"`), `maxWidth` (`640`/`960`/`1280`), `quality`, and `fps`.
2. PC captures the matched window via DWM `PrintWindow` (`PW_RENDERFULLCONTENT`) with automatic screen-region fallback, and streams frames prefixed by a 9-byte header: `[uint32_LE jpegLen][uint16_LE width][uint16_LE height][uint8 flags]` followed by `jpegLen` JPEG bytes (`jpegLen = 0` indicates a `[uint16_LE msgLen][UTF-8 status]` packet).

*(Legacy encrypted stream magics `BAE1`, `BAM2`, `BAP2`, and CTR variants remain accepted by `WifiAudioReceiver.cs` for backwards compatibility; v2.2 defaults to raw PCM after HMAC-SHA256 auth to minimize phone battery usage and latency on trusted local Wi-Fi.)*

---

## 4. Control Channel (TCP 5532, NDJSON)

After an accepted `0x01` auth handshake, both sides exchange one UTF-8 JSON object per line (`\n`).

### Phone → PC Commands

| Command | Example JSON | Description |
| :--- | :--- | :--- |
| `config` | `{"cmd":"config","apps":true,"media":false,"deck":false,"discord":false,"meters":true,"sendArt":true,"intervalMs":250}` | Tab-aware on-demand polling config (skips unused COM/SMTC queries on PC) |
| `volume` | `{"cmd":"volume","id":"chrome","value":0.65}` | Set app or `"master"` volume (`0.0`–`1.0`) |
| `mute` | `{"cmd":"mute","id":"master","value":true}` | Toggle app or `"master"` mute |
| `media` | `{"cmd":"media","action":"play_pause","id":"Spotify.exe"}` | Control a specific SMTC session (`play_pause`, `next`, `prev`, or `seek` with `"posMs"`) |
| `win_input` | `{"cmd":"win_input","action":"key","app":"YouTube","key":"FULLSCREEN"}` | Target a PC window for hotkeys (`FULLSCREEN`/`F`, `CAPTIONS`/`C`, `ESC`, `SPACE`, `FOCUS`), Unicode `text`, direct normalized video `touch_click`/`touch_down`/`touch_move`/`touch_up`/`mouse_scroll` (`nx`, `ny`, `mode`), or relative touchpad `mouse_move`/`mouse_click`/`mouse_scroll` |
| `deck_run` | `{"cmd":"deck_run","id":"a1b2c3d4"}` | Trigger a Stream Deck button (hotkey, app launch, or URL) |
| `deck_add` | `{"cmd":"deck_add","label":"OBS","type":"app","value":"...","color":"cyan","category":"Streaming"}` | Add a custom Stream Deck tile |
| `deck_delete` | `{"cmd":"deck_delete","id":"a1b2c3d4"}` | Remove a Stream Deck tile |
| `discord` | `{"cmd":"discord","action":"mute"}` | Trigger `mute`, `deafen`, `stream`, or `reconnect` (RPC IPC) |
| `power` | `{"cmd":"power","action":"lock"}` | Execute `lock`, `sleep`, `restart`, or `shutdown` (requires PC `AllowRemotePower`) |

### PC → Phone State Broadcast
Sent at the client's configured `intervalMs` (`200`–`3000` ms) and immediately after any command:
```json
{
  "type": "state",
  "device": "Speakers (Realtek Audio)",
  "master": { "volume": 0.72, "mute": false, "peak": 0.18 },
  "apps": [
    { "id": "chrome", "name": "Google Chrome", "volume": 0.8, "mute": false, "peak": 0.14, "active": true }
  ],
  "media": [
    { "id": "Spotify.exe", "app": "Spotify", "title": "...", "artist": "...", "playing": true, "art": "<base64>" }
  ],
  "deck": [
    { "id": "a1b2c3d4", "label": "OBS", "type": "app", "value": "...", "color": "cyan", "category": "Streaming", "icon": "<base64-48x48-png>" }
  ],
  "discord": {
    "rpcConnected": true,
    "status": "CONNECTED",
    "muted": false,
    "deafened": false,
    "channel": "General",
    "lastEvent": "Alex joined General",
    "members": [{ "id": "123", "name": "Alex", "mute": false, "deaf": false }]
  }
}
```
*(Fields for inactive tabs are omitted dynamically to keep bandwidth and CPU near zero.)*
