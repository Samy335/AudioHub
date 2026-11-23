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

/** Active media playback info from Windows SMTC (Spotify, YouTube, VLC, browsers, etc.). */
data class MediaInfo(
    val active: Boolean = false,
    val app: String = "",
    val emblem: String = "none",
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val artHash: String = "",
    val art: Bitmap? = null
)

/** The latest mixer + media information received from the PC. Written by [MixerClient], read by the screen. */
object MixerState {
    @Volatile var connected = false
    @Volatile var status = "IDLE"
    @Volatile var device = ""
    @Volatile var powerAllowed = true
    @Volatile var master = MixerApp("master", "MAIN VOLUME", 0f, false, 0f, true)
    @Volatile var apps: List<MixerApp> = emptyList()
    @Volatile var media = MediaInfo()
}
