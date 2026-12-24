package com.audiohub.phone

import android.graphics.Bitmap

/** One volume slider: the main volume ("master") or one app on the PC. Volume and peak are 0 to 1. */
data class MixerApp(
    val id: String,
    val name: String,
    val volume: Float,
    val mute: Boolean,
    val peak: Float,
    val active: Boolean
)

/** One active media playback session from Windows SMTC (Spotify, YouTube, VLC, etc.). */
data class MediaInfo(
    val id: String = "",
    val appId: String = "",
    val app: String = "",
    val emblem: String = "none",
    val mixerId: String = "",
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val posMs: Long = 0L,
    val durMs: Long = 0L,
    val canSeek: Boolean = false,
    val receivedAtMs: Long = 0L,
    val artHash: String = "",
    val art: Bitmap? = null
)

/** One custom Stream Deck shortcut button synced from the PC. */
data class DeckButtonInfo(
    val id: String,
    val label: String,
    val type: String,
    val value: String,
    val color: String,
    val category: String = "Custom",
    val icon: Bitmap? = null
)

/** One installed Windows Start Menu app discovered on the PC for quick Stream Deck adding. */
data class PcAppInfo(
    val name: String,
    val path: String
)

/** One member currently in the user's Discord voice channel. */
data class DiscordMemberInfo(
    val id: String,
    val name: String,
    val mute: Boolean,
    val deaf: Boolean
)

/** Live Discord state from Windows DiscordRpcService. */
data class DiscordInfo(
    val rpcConnected: Boolean = false,
    val status: String = "HOTKEY MODE",
    val muted: Boolean = false,
    val deafened: Boolean = false,
    val channel: String = "",
    val lastEvent: String = "",
    val muteHotkey: String = "CTRL+SHIFT+M",
    val deafenHotkey: String = "CTRL+SHIFT+D",
    val streamHotkey: String = "CTRL+SHIFT+S",
    val members: List<DiscordMemberInfo> = emptyList()
)

/** The latest mixer + media + deck + discord information received from the PC. */
object MixerState {
    @Volatile var connected = false
    @Volatile var status = "IDLE"
    @Volatile var device = ""
    @Volatile var powerAllowed = true
    @Volatile var master = MixerApp("master", "MAIN VOLUME", 0f, false, 0f, true)
    @Volatile var apps: List<MixerApp> = emptyList()
    @Volatile var mediaSessions: List<MediaInfo> = emptyList()
    @Volatile var deckButtons: List<DeckButtonInfo> = emptyList()
    @Volatile var pcApps: List<PcAppInfo> = emptyList()
    @Volatile var discord = DiscordInfo()
}
